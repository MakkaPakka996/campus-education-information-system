package edu.bsu.campus;

import static edu.bsu.campus.Db.*;

import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Grades {
  private final Db db;
  private final Catalog catalog;
  private final Crypto crypto;
  private final Audit audit;
  private final DataMasking masking;

  public Grades(Db db, Catalog catalog, Crypto crypto, Audit audit, DataMasking masking) {
    this.db = db;
    this.catalog = catalog;
    this.crypto = crypto;
    this.audit = audit;
    this.masking = masking;
  }

  private void writer(Map<String, Object> offering) {
    var actor = Access.roles(Access.Role.ADMIN, Access.Role.TEACHER);
    if (actor.role() == Access.Role.TEACHER && !actor.id().equals(id(offering, "teacher_id")))
      throw ApiException.forbidden();
    if (!str(offering, "status").equals("CLOSED"))
      throw ApiException.conflict(
          "GRADING_NOT_OPEN", "Close enrollment before entering or publishing grades.");
  }

  @Transactional
  public Map<String, Object> save(UUID offeringId, UUID enrollmentId, Requests.Grade input) {
    var offering = catalog.lockedOffering(offeringId);
    writer(offering);
    db.one(
        "SELECT id FROM enrollment WHERE id=? AND offering_id=? AND status='ENROLLED'",
        enrollmentId,
        offeringId);
    var old = db.optional("SELECT * FROM grade WHERE enrollment_id=? FOR UPDATE", enrollmentId);
    Instant now = Instant.now();
    if (old.isEmpty()) {
      if (input.expectedVersion() != -1)
        throw ApiException.conflict("VERSION_CONFLICT", "Use expectedVersion=-1 for a new grade.");
      db.update(
          "INSERT INTO grade(enrollment_id,score,version,published_at,updated_by,updated_at) VALUES(?,?,0,NULL,?,?)",
          enrollmentId,
          input.score(),
          Access.actor().id(),
          now);
    } else {
      if (time(old.get(), "published_at") != null)
        throw ApiException.conflict(
            "GRADE_PUBLISHED", "Published grades require an audited registrar correction.");
      if (num(old.get(), "version") != input.expectedVersion())
        throw ApiException.conflict("VERSION_CONFLICT", "Reload this grade before editing.");
      db.update(
          "UPDATE grade SET score=?,version=version+1,updated_by=?,updated_at=? WHERE enrollment_id=?",
          input.score(),
          Access.actor().id(),
          now,
          enrollmentId);
    }
    audit.record(Access.actor().id(), "GRADE_SAVE_DRAFT", "ENROLLMENT", enrollmentId);
    return camel(db.one("SELECT * FROM grade WHERE enrollment_id=?", enrollmentId));
  }

  @Transactional
  public Map<String, Object> publish(UUID offeringId) {
    var offering = catalog.lockedOffering(offeringId);
    writer(offering);
    if (db.count(
            "SELECT COUNT(*) FROM enrollment WHERE offering_id=? AND status='ENROLLED'", offeringId)
        == 0) throw ApiException.conflict("EMPTY_ROSTER", "There are no enrolled students.");
    if (db.count(
            "SELECT COUNT(*) FROM enrollment e LEFT JOIN grade g ON g.enrollment_id=e.id WHERE e.offering_id=? AND e.status='ENROLLED' AND g.enrollment_id IS NULL",
            offeringId)
        > 0)
      throw ApiException.conflict(
          "MISSING_GRADES", "Enter a grade for every enrolled student first.");
    int count =
        db.update(
            "UPDATE grade SET published_at=?,version=version+1,updated_by=?,updated_at=? WHERE published_at IS NULL AND enrollment_id IN (SELECT id FROM enrollment WHERE offering_id=? AND status='ENROLLED')",
            Instant.now(),
            Access.actor().id(),
            Instant.now(),
            offeringId);
    audit.record(Access.actor().id(), "GRADES_PUBLISH", "OFFERING", offeringId);
    return Map.of("publishedCount", count);
  }

  @Transactional
  public Map<String, Object> correct(UUID enrollmentId, Requests.Correction input) {
    var actor = Access.roles(Access.Role.ADMIN, Access.Role.REGISTRAR);
    var e = db.one("SELECT offering_id FROM enrollment WHERE id=?", enrollmentId);
    catalog.lockedOffering(id(e, "offering_id"));
    var old = db.one("SELECT * FROM grade WHERE enrollment_id=? FOR UPDATE", enrollmentId);
    if (time(old, "published_at") == null)
      throw ApiException.conflict(
          "GRADE_NOT_PUBLISHED", "Use the draft grading workflow before publication.");
    if (num(old, "version") != input.expectedVersion())
      throw ApiException.conflict("VERSION_CONFLICT", "Reload this grade before correcting it.");
    UUID revision = UUID.randomUUID();
    db.update(
        "INSERT INTO grade_revision(id,enrollment_id,old_score,new_score,reason,corrected_by,created_at) VALUES(?,?,?,?,?,?,?)",
        revision,
        enrollmentId,
        old.get("score"),
        input.score(),
        input.reason().strip(),
        actor.id(),
        Instant.now());
    db.update(
        "UPDATE grade SET score=?,version=version+1,updated_by=?,updated_at=? WHERE enrollment_id=?",
        input.score(),
        actor.id(),
        Instant.now(),
        enrollmentId);
    audit.record(actor.id(), "GRADE_CORRECT", "ENROLLMENT", enrollmentId);
    return camel(db.one("SELECT * FROM grade WHERE enrollment_id=?", enrollmentId));
  }

  public PageResult<Map<String, Object>> studentGrades(UUID studentId, int page, int size) {
    var actor = Access.actor();
    if (!Access.registrar(actor)
        && !(actor.role() == Access.Role.STUDENT && actor.id().equals(studentId)))
      throw ApiException.forbidden();
    PageResult.validate(page, size);
    String from =
        " FROM grade g JOIN enrollment e ON e.id=g.enrollment_id JOIN course c ON c.id=e.course_id WHERE e.student_id=? AND e.status='ENROLLED' AND g.published_at IS NOT NULL";
    var rows =
        db
            .list(
                "SELECT g.enrollment_id,e.offering_id,e.term_id,c.code AS course_code,c.name AS course_name,c.credits,g.score,g.version,g.published_at"
                    + from
                    + " ORDER BY e.created_at DESC,e.id LIMIT ? OFFSET ?",
                studentId,
                size,
                page * size)
            .stream()
            .map(Db::camel)
            .toList();
    audit.record(actor.id(), "TRANSCRIPT_READ", "USER", studentId);
    return new PageResult<>(rows, page, size, db.count("SELECT COUNT(*)" + from, studentId));
  }

  @Transactional
  public PageResult<Map<String, Object>> offeringGrades(
      UUID offeringId,
      int page,
      int size,
      DataMasking.Disclosure disclosure,
      DataMasking.Purpose purpose) {
    var offering = db.one("SELECT * FROM course_offering WHERE id=?", offeringId);
    catalog.authorizeRoster(offering);
    var display = masking.view(DataMasking.Scope.TEACHING, disclosure, purpose);
    PageResult.validate(page, size);
    var rows =
        db.list(
            "SELECT e.id AS enrollment_id,e.student_id,u.name_cipher,s.number_cipher,g.score,g.version,g.published_at FROM enrollment e JOIN app_user u ON u.id=e.student_id JOIN student_profile s ON s.user_id=e.student_id LEFT JOIN grade g ON g.enrollment_id=e.id WHERE e.offering_id=? AND e.status='ENROLLED' ORDER BY e.id LIMIT ? OFFSET ?",
            offeringId,
            size,
            page * size);
    var result =
        rows.stream()
            .map(
                r -> {
                  Map<String, Object> item = camel(r);
                  item.remove("nameCipher");
                  item.remove("numberCipher");
                  item.put(
                      "fullName",
                      display.name(
                          id(r, "student_id"),
                          crypto.decrypt(id(r, "student_id"), "name", str(r, "name_cipher"))));
                  item.put(
                      "studentNumber",
                      display.number(
                          id(r, "student_id"),
                          crypto.decrypt(
                              id(r, "student_id"), "studentNumber", str(r, "number_cipher"))));
                  item.put("dataVisibility", display.visibility(id(r, "student_id")));
                  return item;
                })
            .toList();
    audit.record(Access.actor().id(), "GRADEBOOK_READ", "OFFERING", offeringId);
    masking.record(display, "OFFERING_GRADEBOOK", offeringId);
    return new PageResult<>(
        result,
        page,
        size,
        db.count(
            "SELECT COUNT(*) FROM enrollment WHERE offering_id=? AND status='ENROLLED'",
            offeringId));
  }

  public List<Map<String, Object>> history(UUID enrollmentId) {
    var actor = Access.actor();
    var e =
        db.one(
            "SELECT e.student_id,o.teacher_id FROM enrollment e JOIN course_offering o ON o.id=e.offering_id WHERE e.id=?",
            enrollmentId);
    if (!Access.registrar(actor)
        && !actor.id().equals(id(e, "student_id"))
        && !(actor.role() == Access.Role.TEACHER && actor.id().equals(id(e, "teacher_id"))))
      throw ApiException.forbidden();
    return db
        .list(
            "SELECT * FROM grade_revision WHERE enrollment_id=? ORDER BY created_at,id",
            enrollmentId)
        .stream()
        .map(Db::camel)
        .toList();
  }
}
