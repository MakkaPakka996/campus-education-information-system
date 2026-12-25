package edu.bsu.campus;

import static edu.bsu.campus.Db.*;

import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Catalog {
  private final Db db;
  private final Crypto crypto;
  private final Accounts accounts;
  private final Audit audit;
  private final DataMasking masking;

  public Catalog(Db db, Crypto crypto, Accounts accounts, Audit audit, DataMasking masking) {
    this.db = db;
    this.crypto = crypto;
    this.accounts = accounts;
    this.audit = audit;
    this.masking = masking;
  }

  private Access.Principal staff() {
    return Access.roles(Access.Role.ADMIN, Access.Role.REGISTRAR);
  }

  public PageResult<Map<String, Object>> list(String kind, int page, int size) {
    Access.actor();
    PageResult.validate(page, size);
    String table =
        switch (kind) {
          case "departments" -> "department";
          case "classes" -> "academic_class";
          case "terms" -> "academic_term";
          case "courses" -> "course";
          default -> throw ApiException.missing();
        };
    return new PageResult<>(
        db
            .list("SELECT * FROM " + table + " ORDER BY code LIMIT ? OFFSET ?", size, page * size)
            .stream()
            .map(Db::camel)
            .toList(),
        page,
        size,
        db.count("SELECT COUNT(*) FROM " + table));
  }

  private void department(UUID id) {
    var row = db.one("SELECT * FROM department WHERE id=?", id);
    if (!bool(row, "active"))
      throw ApiException.conflict("DEPARTMENT_INACTIVE", "The department is inactive.");
  }

  @Transactional
  public Map<String, Object> department(UUID id, Requests.Department input) {
    var actor = staff();
    UUID key = id == null ? UUID.randomUUID() : id;
    if (id == null)
      db.update(
          "INSERT INTO department(id,code,name,active) VALUES(?,?,?,?)",
          key,
          input.code().toUpperCase(Locale.ROOT),
          input.name().strip(),
          input.active());
    else {
      db.one("SELECT id FROM department WHERE id=? FOR UPDATE", id);
      db.update(
          "UPDATE department SET code=?,name=?,active=? WHERE id=?",
          input.code().toUpperCase(Locale.ROOT),
          input.name().strip(),
          input.active(),
          id);
    }
    audit.record(actor.id(), "DEPARTMENT_SAVE", "DEPARTMENT", key);
    return camel(db.one("SELECT * FROM department WHERE id=?", key));
  }

  @Transactional
  public Map<String, Object> schoolClass(Requests.SchoolClass input) {
    var actor = staff();
    department(input.departmentId());
    UUID id = UUID.randomUUID();
    db.update(
        "INSERT INTO academic_class(id,department_id,code,name,entry_year) VALUES(?,?,?,?,?)",
        id,
        input.departmentId(),
        input.code().toUpperCase(Locale.ROOT),
        input.name().strip(),
        input.entryYear());
    audit.record(actor.id(), "CLASS_CREATE", "CLASS", id);
    return camel(db.one("SELECT * FROM academic_class WHERE id=?", id));
  }

  @Transactional
  public Map<String, Object> course(UUID id, Requests.Course input) {
    var actor = staff();
    department(input.departmentId());
    UUID key = id == null ? UUID.randomUUID() : id;
    if (id == null)
      db.update(
          "INSERT INTO course(id,department_id,code,name,description,credits,active) VALUES(?,?,?,?,?,?,?)",
          key,
          input.departmentId(),
          input.code().toUpperCase(Locale.ROOT),
          input.name().strip(),
          input.description(),
          input.credits(),
          input.active());
    else {
      var old = db.one("SELECT * FROM course WHERE id=? FOR UPDATE", id);
      if (db.count("SELECT COUNT(*) FROM course_offering WHERE course_id=?", id) > 0
          && (!id(old, "department_id").equals(input.departmentId())
              || !str(old, "code").equals(input.code().toUpperCase(Locale.ROOT))
              || !str(old, "name").equals(input.name().strip())
              || ((java.math.BigDecimal) old.get("credits")).compareTo(input.credits()) != 0))
        throw ApiException.conflict(
            "COURSE_IN_USE",
            "Create a new course version to change the identity or credits of a scheduled course.");
      db.update(
          "UPDATE course SET department_id=?,code=?,name=?,description=?,credits=?,active=? WHERE id=?",
          input.departmentId(),
          input.code().toUpperCase(Locale.ROOT),
          input.name().strip(),
          input.description(),
          input.credits(),
          input.active(),
          id);
    }
    audit.record(actor.id(), "COURSE_SAVE", "COURSE", key);
    return camel(db.one("SELECT * FROM course WHERE id=?", key));
  }

  @Transactional
  public Map<String, Object> term(Requests.Term input) {
    var actor = staff();
    if (!input.endsOn().isAfter(input.startsOn())
        || !input.enrollmentClosesAt().isAfter(input.enrollmentOpensAt())
        || input
            .enrollmentClosesAt()
            .isAfter(input.endsOn().plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC)))
      throw ApiException.bad("INVALID_TERM_DATES", "Check term dates and enrollment window.");
    UUID id = UUID.randomUUID();
    db.update(
        "INSERT INTO academic_term(id,code,name,starts_on,ends_on,enrollment_opens_at,enrollment_closes_at) VALUES(?,?,?,?,?,?,?)",
        id,
        input.code().toUpperCase(Locale.ROOT),
        input.name().strip(),
        input.startsOn(),
        input.endsOn(),
        input.enrollmentOpensAt(),
        input.enrollmentClosesAt());
    audit.record(actor.id(), "TERM_CREATE", "TERM", id);
    return camel(db.one("SELECT * FROM academic_term WHERE id=?", id));
  }

  private void userRole(UUID user, Access.Role role) {
    var row = accounts.raw(user);
    if (!str(row, "role").equals(role.name()) || !bool(row, "enabled"))
      throw ApiException.bad(
          "INVALID_PROFILE_ACCOUNT", "Choose an enabled account with the matching role.");
  }

  @Transactional
  public Map<String, Object> student(Requests.Student input) {
    var actor = staff();
    userRole(input.userId(), Access.Role.STUDENT);
    db.one("SELECT id FROM academic_class WHERE id=?", input.classId());
    db.update(
        "INSERT INTO student_profile(user_id,class_id,number_cipher,number_lookup,status) VALUES(?,?,?,?,'ACTIVE')",
        input.userId(),
        input.classId(),
        crypto.encrypt(input.userId(), "studentNumber", input.studentNumber()),
        crypto.lookup("studentNumber", input.studentNumber()));
    audit.record(actor.id(), "STUDENT_CREATE", "USER", input.userId());
    return studentView(input.userId());
  }

  @Transactional
  public Map<String, Object> updateStudent(UUID id, Requests.StudentUpdate input) {
    var actor = staff();
    db.one("SELECT user_id FROM student_profile WHERE user_id=? FOR UPDATE", id);
    db.one("SELECT id FROM academic_class WHERE id=?", input.classId());
    db.update(
        "UPDATE student_profile SET class_id=?,status=? WHERE user_id=?",
        input.classId(),
        input.status(),
        id);
    audit.record(actor.id(), "STUDENT_UPDATE", "USER", id);
    return studentView(id);
  }

  @Transactional
  public Map<String, Object> teacher(Requests.Teacher input) {
    var actor = staff();
    userRole(input.userId(), Access.Role.TEACHER);
    department(input.departmentId());
    db.update(
        "INSERT INTO teacher_profile(user_id,department_id,number_cipher,number_lookup) VALUES(?,?,?,?)",
        input.userId(),
        input.departmentId(),
        crypto.encrypt(input.userId(), "employeeNumber", input.employeeNumber()),
        crypto.lookup("employeeNumber", input.employeeNumber()));
    audit.record(actor.id(), "TEACHER_CREATE", "USER", input.userId());
    return teacherView(input.userId());
  }

  public Map<String, Object> studentView(UUID id) {
    return studentView(id, DataMasking.Disclosure.DEFAULT, null);
  }

  @Transactional
  public Map<String, Object> studentView(
      UUID id, DataMasking.Disclosure disclosure, DataMasking.Purpose purpose) {
    var actor = Access.actor();
    if (!Access.registrar(actor) && !actor.id().equals(id)) throw ApiException.forbidden();
    var display = masking.view(DataMasking.Scope.ACADEMIC, disclosure, purpose);
    var result = studentProfile(id, display);
    masking.record(display, "STUDENT_PROFILE", id);
    return result;
  }

  private Map<String, Object> studentProfile(UUID id, DataMasking.View display) {
    var r = db.one("SELECT * FROM student_profile WHERE user_id=?", id);
    return Map.of(
        "userId",
        id,
        "studentNumber",
        display.number(id, crypto.decrypt(id, "studentNumber", str(r, "number_cipher"))),
        "fullName",
        display.name(id, accounts.fullName(id)),
        "classId",
        r.get("class_id"),
        "status",
        r.get("status"),
        "dataVisibility",
        display.visibility(id));
  }

  public Map<String, Object> teacherView(UUID id) {
    return teacherView(id, DataMasking.Disclosure.DEFAULT, null);
  }

  @Transactional
  public Map<String, Object> teacherView(
      UUID id, DataMasking.Disclosure disclosure, DataMasking.Purpose purpose) {
    var actor = Access.actor();
    if (!Access.registrar(actor) && !actor.id().equals(id)) throw ApiException.forbidden();
    var display = masking.view(DataMasking.Scope.ACADEMIC, disclosure, purpose);
    var result = teacherProfile(id, display);
    masking.record(display, "TEACHER_PROFILE", id);
    return result;
  }

  private Map<String, Object> teacherProfile(UUID id, DataMasking.View display) {
    var r = db.one("SELECT * FROM teacher_profile WHERE user_id=?", id);
    return Map.of(
        "userId",
        id,
        "employeeNumber",
        display.number(id, crypto.decrypt(id, "employeeNumber", str(r, "number_cipher"))),
        "fullName",
        display.name(id, accounts.fullName(id)),
        "departmentId",
        r.get("department_id"),
        "dataVisibility",
        display.visibility(id));
  }

  @Transactional
  public PageResult<Map<String, Object>> profiles(
      boolean students,
      int page,
      int size,
      DataMasking.Disclosure disclosure,
      DataMasking.Purpose purpose) {
    staff();
    var display = masking.view(DataMasking.Scope.ACADEMIC, disclosure, purpose);
    PageResult.validate(page, size);
    String table = students ? "student_profile" : "teacher_profile";
    var items =
        db
            .list(
                "SELECT user_id FROM " + table + " ORDER BY user_id LIMIT ? OFFSET ?",
                size,
                page * size)
            .stream()
            .map(
                r ->
                    students
                        ? studentProfile(id(r, "user_id"), display)
                        : teacherProfile(id(r, "user_id"), display))
            .toList();
    var result = new PageResult<>(items, page, size, db.count("SELECT COUNT(*) FROM " + table));
    masking.record(display, students ? "STUDENT_PROFILE_LIST" : "TEACHER_PROFILE_LIST", null);
    return result;
  }

  @Transactional
  public PageResult<Map<String, Object>> availableAccounts(
      Access.Role role,
      int page,
      int size,
      DataMasking.Disclosure disclosure,
      DataMasking.Purpose purpose) {
    staff();
    var display = masking.view(DataMasking.Scope.ACADEMIC, disclosure, purpose);
    PageResult.validate(page, size);
    if (role != Access.Role.STUDENT && role != Access.Role.TEACHER)
      throw ApiException.bad("INVALID_ROLE", "Choose STUDENT or TEACHER.");
    var items =
        db
            .list(
                "SELECT id,login_name,name_cipher FROM app_user WHERE role=? AND enabled=TRUE ORDER BY login_name LIMIT ? OFFSET ?",
                role.name(),
                size,
                page * size)
            .stream()
            .map(
                r ->
                    Map.<String, Object>of(
                        "id",
                        r.get("id"),
                        "loginName",
                        r.get("login_name"),
                        "fullName",
                        display.name(
                            id(r, "id"),
                            crypto.decrypt(id(r, "id"), "name", str(r, "name_cipher"))),
                        "dataVisibility",
                        display.visibility(id(r, "id"))))
            .toList();
    var result =
        new PageResult<>(
            items,
            page,
            size,
            db.count("SELECT COUNT(*) FROM app_user WHERE role=? AND enabled=TRUE", role.name()));
    masking.record(display, "AVAILABLE_ACCOUNT_LIST", role);
    return result;
  }

  private void validateMeetings(List<Requests.Meeting> meetings) {
    for (int i = 0; i < meetings.size(); i++) {
      var a = meetings.get(i);
      if (a.endPeriod() < a.startPeriod())
        throw ApiException.bad("INVALID_MEETING", "End period must not precede start period.");
      for (int j = 0; j < i; j++) {
        var b = meetings.get(j);
        if (a.weekday() == b.weekday()
            && a.startPeriod() <= b.endPeriod()
            && a.endPeriod() >= b.startPeriod())
          throw ApiException.conflict(
              "MEETING_OVERLAP", "Meetings of one offering must not overlap.");
      }
    }
  }

  private void saveMeetings(UUID id, List<Requests.Meeting> meetings) {
    int n = 0;
    for (var m : meetings)
      db.update(
          "INSERT INTO offering_meeting(offering_id,ordinal,weekday,start_period,end_period,room) VALUES(?,?,?,?,?,?)",
          id,
          ++n,
          m.weekday(),
          m.startPeriod(),
          m.endPeriod(),
          m.room().strip().toUpperCase(Locale.ROOT));
  }

  private void activeCourse(UUID id) {
    var r = db.one("SELECT * FROM course WHERE id=?", id);
    if (!bool(r, "active"))
      throw ApiException.conflict("COURSE_INACTIVE", "The course is inactive.");
  }

  private void teacherAvailable(UUID id) {
    userRole(id, Access.Role.TEACHER);
    db.one("SELECT user_id FROM teacher_profile WHERE user_id=?", id);
  }

  @Transactional
  public Map<String, Object> offering(Requests.Offering input) {
    var actor = staff();
    validateMeetings(input.meetings());
    db.one("SELECT id FROM course WHERE id=? FOR UPDATE", input.courseId());
    activeCourse(input.courseId());
    teacherAvailable(input.teacherId());
    db.one("SELECT id FROM academic_term WHERE id=? FOR UPDATE", input.termId());
    UUID id = UUID.randomUUID();
    db.update(
        "INSERT INTO course_offering(id,course_id,term_id,teacher_id,section,capacity,status,version) VALUES(?,?,?,?,?,?,'DRAFT',0)",
        id,
        input.courseId(),
        input.termId(),
        input.teacherId(),
        input.section().strip(),
        input.capacity());
    saveMeetings(id, input.meetings());
    audit.record(actor.id(), "OFFERING_CREATE", "OFFERING", id);
    return offeringView(id);
  }

  public Map<String, Object> lockedOffering(UUID id) {
    var hint = db.one("SELECT term_id FROM course_offering WHERE id=?", id);
    db.one("SELECT id FROM academic_term WHERE id=? FOR UPDATE", hint.get("term_id"));
    return db.one("SELECT * FROM course_offering WHERE id=? FOR UPDATE", id);
  }

  @Transactional
  public Map<String, Object> editOffering(UUID id, Requests.OfferingEdit input) {
    var actor = staff();
    var row = lockedOffering(id);
    if (!str(row, "status").equals("DRAFT"))
      throw ApiException.conflict("OFFERING_IMMUTABLE", "Published schedules cannot be edited.");
    version(row, input.expectedVersion());
    validateMeetings(input.meetings());
    teacherAvailable(input.teacherId());
    db.update(
        "UPDATE course_offering SET teacher_id=?,capacity=?,version=version+1 WHERE id=?",
        input.teacherId(),
        input.capacity(),
        id);
    db.update("DELETE FROM offering_meeting WHERE offering_id=?", id);
    saveMeetings(id, input.meetings());
    audit.record(actor.id(), "OFFERING_EDIT", "OFFERING", id);
    return offeringView(id);
  }

  @Transactional
  public void removeDraft(UUID id) {
    var actor = staff();
    var row = lockedOffering(id);
    if (!str(row, "status").equals("DRAFT"))
      throw ApiException.conflict("OFFERING_IMMUTABLE", "Only draft offerings can be removed.");
    db.update("DELETE FROM offering_meeting WHERE offering_id=?", id);
    db.update("DELETE FROM course_offering WHERE id=?", id);
    audit.record(actor.id(), "OFFERING_DELETE_DRAFT", "OFFERING", id);
  }

  private void version(Map<String, Object> row, int expected) {
    if (num(row, "version") != expected)
      throw ApiException.conflict(
          "VERSION_CONFLICT", "The resource changed. Reload it before retrying.");
  }

  @Transactional
  public Map<String, Object> transition(UUID id, Requests.OfferingState input) {
    var actor = staff();
    var row = lockedOffering(id);
    version(row, input.expectedVersion());
    String before = str(row, "status");
    if (!Map.of("DRAFT", "OPEN", "OPEN", "CLOSED", "CLOSED", "ARCHIVED")
        .getOrDefault(before, "")
        .equals(input.status()))
      throw ApiException.conflict("INVALID_TRANSITION", "Invalid offering state transition.");
    if (input.status().equals("OPEN")) {
      activeCourse(id(row, "course_id"));
      teacherAvailable(id(row, "teacher_id"));
      var term = db.one("SELECT * FROM academic_term WHERE id=?", row.get("term_id"));
      if (date(term, "ends_on").isBefore(LocalDate.now(ZoneOffset.UTC)))
        throw ApiException.conflict("TERM_ENDED", "The term has ended.");
      for (var m : meetings(id))
        if (db.count(
                "SELECT COUNT(*) FROM offering_meeting m JOIN course_offering o ON o.id=m.offering_id WHERE o.term_id=? AND o.id<>? AND o.status<>'DRAFT' AND m.weekday=? AND m.start_period<=? AND m.end_period>=? AND (o.teacher_id=? OR m.room=?)",
                row.get("term_id"),
                id,
                m.get("weekday"),
                m.get("endPeriod"),
                m.get("startPeriod"),
                row.get("teacher_id"),
                m.get("room"))
            > 0)
          throw ApiException.conflict(
              "SCHEDULE_CONFLICT", "The teacher or room is already scheduled for this period.");
    }
    if (input.status().equals("ARCHIVED")
        && db.count(
                "SELECT COUNT(*) FROM enrollment e LEFT JOIN grade g ON g.enrollment_id=e.id WHERE e.offering_id=? AND e.status='ENROLLED' AND g.published_at IS NULL",
                id)
            > 0)
      throw ApiException.conflict(
          "UNPUBLISHED_GRADES", "Publish all enrolled students' grades before archiving.");
    db.update(
        "UPDATE course_offering SET status=?,version=version+1 WHERE id=?", input.status(), id);
    audit.record(actor.id(), "OFFERING_" + input.status(), "OFFERING", id);
    return offeringView(id);
  }

  public List<Map<String, Object>> meetings(UUID id) {
    return db
        .list(
            "SELECT ordinal,weekday,start_period,end_period,room FROM offering_meeting WHERE offering_id=? ORDER BY ordinal",
            id)
        .stream()
        .map(Db::camel)
        .toList();
  }

  public Map<String, Object> offeringView(UUID id) {
    var actor = Access.actor();
    var r =
        db.one(
            "SELECT o.*,c.code AS course_code,c.name AS course_name,c.credits FROM course_offering o JOIN course c ON c.id=o.course_id WHERE o.id=?",
            id);
    if (str(r, "status").equals("DRAFT")
        && !Access.registrar(actor)
        && !actor.id().equals(id(r, "teacher_id"))) throw ApiException.missing();
    Map<String, Object> result = camel(r);
    result.put("teacherName", accounts.fullName(id(r, "teacher_id")));
    result.put(
        "enrolledCount",
        db.count("SELECT COUNT(*) FROM enrollment WHERE offering_id=? AND status='ENROLLED'", id));
    result.put("meetings", meetings(id));
    return result;
  }

  public PageResult<Map<String, Object>> offerings(UUID termId, boolean mine, int page, int size) {
    var actor = Access.actor();
    PageResult.validate(page, size);
    String where = " WHERE 1=1";
    List<Object> args = new ArrayList<>();
    if (termId != null) {
      where += " AND term_id=?";
      args.add(termId);
    }
    if (mine) {
      if (actor.role() != Access.Role.TEACHER) throw ApiException.forbidden();
      where += " AND teacher_id=?";
      args.add(actor.id());
    } else if (!Access.registrar(actor)) {
      where += " AND (status<>'DRAFT' OR teacher_id=?)";
      args.add(actor.id());
    }
    long total = db.count("SELECT COUNT(*) FROM course_offering" + where, args.toArray());
    args.add(size);
    args.add(page * size);
    var items =
        db
            .list(
                "SELECT id FROM course_offering" + where + " ORDER BY id LIMIT ? OFFSET ?",
                args.toArray())
            .stream()
            .map(r -> offeringView(id(r, "id")))
            .toList();
    return new PageResult<>(items, page, size, total);
  }

  public void authorizeRoster(Map<String, Object> offering) {
    var actor = Access.actor();
    if (!Access.registrar(actor)
        && !(actor.role() == Access.Role.TEACHER && actor.id().equals(id(offering, "teacher_id"))))
      throw ApiException.forbidden();
  }
}
