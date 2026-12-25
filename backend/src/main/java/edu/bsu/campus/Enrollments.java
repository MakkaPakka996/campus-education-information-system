package edu.bsu.campus;

import static edu.bsu.campus.Db.*;

import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Enrollments {
  private final Db db;
  private final Catalog catalog;
  private final Crypto crypto;
  private final Audit audit;
  private final DataMasking masking;

  public Enrollments(Db db, Catalog catalog, Crypto crypto, Audit audit, DataMasking masking) {
    this.db = db;
    this.catalog = catalog;
    this.crypto = crypto;
    this.audit = audit;
    this.masking = masking;
  }

  private void window(Map<String, Object> offering) {
    var term = db.one("SELECT * FROM academic_term WHERE id=?", offering.get("term_id"));
    Instant now = Instant.now();
    if (!str(offering, "status").equals("OPEN")
        || now.isBefore(time(term, "enrollment_opens_at"))
        || !now.isBefore(time(term, "enrollment_closes_at")))
      throw ApiException.conflict(
          "ENROLLMENT_CLOSED", "The offering is not open for enrollment changes.");
  }

  @Transactional
  public Map<String, Object> join(UUID offeringId) {
    var actor = Access.roles(Access.Role.STUDENT);
    var offering = catalog.lockedOffering(offeringId);
    window(offering);
    var student = db.one("SELECT * FROM student_profile WHERE user_id=? FOR UPDATE", actor.id());
    if (!str(student, "status").equals("ACTIVE"))
      throw ApiException.conflict("STUDENT_INACTIVE", "Only active students may enroll.");
    if (!bool(db.one("SELECT active FROM course WHERE id=?", offering.get("course_id")), "active"))
      throw ApiException.conflict("COURSE_INACTIVE", "The course is inactive.");
    var previous =
        db.optional(
            "SELECT * FROM enrollment WHERE student_id=? AND course_id=? AND term_id=?",
            actor.id(),
            offering.get("course_id"),
            offering.get("term_id"));
    if (previous.isPresent() && str(previous.get(), "status").equals("ENROLLED"))
      throw ApiException.conflict(
          "ALREADY_ENROLLED", "You already have a section of this course in this term.");
    if (db.count(
            "SELECT COUNT(*) FROM enrollment WHERE offering_id=? AND status='ENROLLED'", offeringId)
        >= num(offering, "capacity"))
      throw ApiException.conflict("OFFERING_FULL", "No seats remain.");
    for (var meeting : catalog.meetings(offeringId))
      if (db.count(
              "SELECT COUNT(*) FROM enrollment e JOIN offering_meeting m ON m.offering_id=e.offering_id WHERE e.student_id=? AND e.term_id=? AND e.status='ENROLLED' AND m.weekday=? AND m.start_period<=? AND m.end_period>=?",
              actor.id(),
              offering.get("term_id"),
              meeting.get("weekday"),
              meeting.get("endPeriod"),
              meeting.get("startPeriod"))
          > 0)
        throw ApiException.conflict(
            "TIMETABLE_CONFLICT", "This offering overlaps your current timetable.");
    UUID id = previous.isPresent() ? id(previous.get(), "id") : UUID.randomUUID();
    Instant now = Instant.now();
    if (previous.isPresent()) {
      if (db.count("SELECT COUNT(*) FROM grade WHERE enrollment_id=?", id) > 0)
        throw ApiException.conflict("GRADE_EXISTS", "A graded enrollment cannot change sections.");
      db.update(
          "UPDATE enrollment SET offering_id=?,status='ENROLLED',updated_at=? WHERE id=?",
          offeringId,
          now,
          id);
    } else
      db.update(
          "INSERT INTO enrollment(id,offering_id,course_id,term_id,student_id,status,created_at,updated_at) VALUES(?,?,?,?,?,'ENROLLED',?,?)",
          id,
          offeringId,
          offering.get("course_id"),
          offering.get("term_id"),
          actor.id(),
          now,
          now);
    audit.record(actor.id(), "ENROLL", "ENROLLMENT", id);
    return view(id);
  }

  @Transactional
  public void drop(UUID id) {
    var actor = Access.roles(Access.Role.STUDENT);
    var hint = db.one("SELECT * FROM enrollment WHERE id=? AND student_id=?", id, actor.id());
    var offering = catalog.lockedOffering(id(hint, "offering_id"));
    window(offering);
    db.one("SELECT user_id FROM student_profile WHERE user_id=? FOR UPDATE", actor.id());
    var row = db.one("SELECT * FROM enrollment WHERE id=? FOR UPDATE", id);
    if (!str(row, "status").equals("ENROLLED"))
      throw ApiException.conflict("NOT_ENROLLED", "This enrollment is already dropped.");
    if (db.count("SELECT COUNT(*) FROM grade WHERE enrollment_id=?", id) > 0)
      throw ApiException.conflict("GRADE_EXISTS", "A graded enrollment cannot be dropped.");
    db.update("UPDATE enrollment SET status='DROPPED',updated_at=? WHERE id=?", Instant.now(), id);
    audit.record(actor.id(), "DROP", "ENROLLMENT", id);
  }

  Map<String, Object> view(UUID id) {
    return camel(
        db.one(
            "SELECT e.*,c.code AS course_code,c.name AS course_name,c.credits FROM enrollment e JOIN course c ON c.id=e.course_id WHERE e.id=?",
            id));
  }

  public PageResult<Map<String, Object>> mine(int page, int size) {
    var actor = Access.roles(Access.Role.STUDENT);
    PageResult.validate(page, size);
    var rows =
        db
            .list(
                "SELECT id FROM enrollment WHERE student_id=? ORDER BY created_at DESC,id LIMIT ? OFFSET ?",
                actor.id(),
                size,
                page * size)
            .stream()
            .map(r -> view(id(r, "id")))
            .toList();
    return new PageResult<>(
        rows,
        page,
        size,
        db.count("SELECT COUNT(*) FROM enrollment WHERE student_id=?", actor.id()));
  }

  @Transactional
  public PageResult<Map<String, Object>> roster(
      UUID offeringId,
      int page,
      int size,
      DataMasking.Disclosure disclosure,
      DataMasking.Purpose purpose) {
    PageResult.validate(page, size);
    var offering = db.one("SELECT * FROM course_offering WHERE id=?", offeringId);
    catalog.authorizeRoster(offering);
    var display = masking.view(DataMasking.Scope.TEACHING, disclosure, purpose);
    var rows =
        db.list(
            "SELECT e.id AS enrollment_id,e.student_id,e.status,u.name_cipher,s.number_cipher FROM enrollment e JOIN app_user u ON u.id=e.student_id JOIN student_profile s ON s.user_id=e.student_id WHERE e.offering_id=? AND e.status='ENROLLED' ORDER BY e.id LIMIT ? OFFSET ?",
            offeringId,
            size,
            page * size);
    var result =
        rows.stream()
            .map(
                r ->
                    Map.<String, Object>of(
                        "enrollmentId",
                        r.get("enrollment_id"),
                        "studentId",
                        r.get("student_id"),
                        "status",
                        r.get("status"),
                        "fullName",
                        display.name(
                            id(r, "student_id"),
                            crypto.decrypt(id(r, "student_id"), "name", str(r, "name_cipher"))),
                        "studentNumber",
                        display.number(
                            id(r, "student_id"),
                            crypto.decrypt(
                                id(r, "student_id"), "studentNumber", str(r, "number_cipher"))),
                        "dataVisibility",
                        display.visibility(id(r, "student_id"))))
            .toList();
    audit.record(Access.actor().id(), "ROSTER_READ", "OFFERING", offeringId);
    masking.record(display, "OFFERING_ROSTER", offeringId);
    return new PageResult<>(
        result,
        page,
        size,
        db.count(
            "SELECT COUNT(*) FROM enrollment WHERE offering_id=? AND status='ENROLLED'",
            offeringId));
  }
}
