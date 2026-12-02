package edu.bsu.campus;

import static edu.bsu.campus.Db.*;

import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PrivacyService {
  private final Db db;
  private final Crypto crypto;
  private final Accounts accounts;
  private final Catalog catalog;
  private final Audit audit;

  public PrivacyService(Db db, Crypto crypto, Accounts accounts, Catalog catalog, Audit audit) {
    this.db = db;
    this.crypto = crypto;
    this.accounts = accounts;
    this.catalog = catalog;
    this.audit = audit;
  }

  private Map<String, Object> view(Map<String, Object> row) {
    UUID id = id(row, "id");
    Map<String, Object> item = camel(row);
    item.remove("detailsCipher");
    item.remove("responseCipher");
    item.put("details", crypto.decrypt(id, "details", str(row, "details_cipher")));
    item.put("response", crypto.decrypt(id, "response", str(row, "response_cipher")));
    return item;
  }

  @Transactional
  public Map<String, Object> create(Requests.Privacy input) {
    var actor = Access.actor();
    UUID id = UUID.randomUUID();
    Instant now = Instant.now();
    db.update(
        "INSERT INTO privacy_request(id,user_id,type,details_cipher,status,created_at,updated_at) VALUES(?,?,?,?,'OPEN',?,?)",
        id,
        actor.id(),
        input.type(),
        crypto.encrypt(id, "details", input.details()),
        now,
        now);
    audit.record(actor.id(), "PRIVACY_REQUEST", "PRIVACY_REQUEST", id);
    return view(db.one("SELECT * FROM privacy_request WHERE id=?", id));
  }

  public PageResult<Map<String, Object>> requests(boolean all, int page, int size) {
    var actor = Access.actor();
    if (all) Access.roles(Access.Role.ADMIN);
    PageResult.validate(page, size);
    String where = all ? "" : " WHERE user_id=?";
    List<Object> args = new ArrayList<>();
    if (!all) args.add(actor.id());
    long total = db.count("SELECT COUNT(*) FROM privacy_request" + where, args.toArray());
    args.add(size);
    args.add(page * size);
    return new PageResult<>(
        db
            .list(
                "SELECT * FROM privacy_request"
                    + where
                    + " ORDER BY created_at DESC,id LIMIT ? OFFSET ?",
                args.toArray())
            .stream()
            .map(this::view)
            .toList(),
        page,
        size,
        total);
  }

  @Transactional
  public Map<String, Object> resolve(UUID id, Requests.PrivacyResolution input) {
    var actor = Access.roles(Access.Role.ADMIN);
    var request = db.one("SELECT * FROM privacy_request WHERE id=? FOR UPDATE", id);
    if (!str(request, "status").equals("OPEN"))
      throw ApiException.conflict("REQUEST_CLOSED", "This request is already resolved.");
    db.update(
        "UPDATE privacy_request SET status=?,response_cipher=?,handled_by=?,updated_at=? WHERE id=?",
        input.status(),
        crypto.encrypt(id, "response", input.response()),
        actor.id(),
        Instant.now(),
        id);
    audit.record(actor.id(), "PRIVACY_RESOLVE", "PRIVACY_REQUEST", id);
    return view(db.one("SELECT * FROM privacy_request WHERE id=?", id));
  }

  @Transactional
  public Map<String, Object> export() {
    var actor = Access.actor();
    Map<String, Object> result = new LinkedHashMap<>();
    result.put("formatVersion", "1.0");
    result.put("exportedAt", Instant.now());
    result.put("account", accounts.view(actor.id()));
    if (actor.role() == Access.Role.STUDENT
        && db.count("SELECT COUNT(*) FROM student_profile WHERE user_id=?", actor.id()) > 0) {
      result.put("studentProfile", catalog.studentView(actor.id()));
      result.put(
          "enrollments",
          db
              .list(
                  "SELECT * FROM enrollment WHERE student_id=? ORDER BY created_at,id", actor.id())
              .stream()
              .map(Db::camel)
              .toList());
      result.put(
          "publishedGrades",
          db
              .list(
                  "SELECT g.enrollment_id,g.score,g.version,g.published_at FROM grade g JOIN enrollment e ON e.id=g.enrollment_id WHERE e.student_id=? AND g.published_at IS NOT NULL ORDER BY g.enrollment_id",
                  actor.id())
              .stream()
              .map(Db::camel)
              .toList());
    }
    if (actor.role() == Access.Role.TEACHER
        && db.count("SELECT COUNT(*) FROM teacher_profile WHERE user_id=?", actor.id()) > 0)
      result.put("teacherProfile", catalog.teacherView(actor.id()));
    result.put(
        "privacyRequests",
        db
            .list(
                "SELECT * FROM privacy_request WHERE user_id=? ORDER BY created_at,id", actor.id())
            .stream()
            .map(this::view)
            .toList());
    audit.record(actor.id(), "PERSONAL_DATA_EXPORT", "USER", actor.id());
    return result;
  }

  public PageResult<Map<String, Object>> audit(int page, int size) {
    Access.roles(Access.Role.ADMIN);
    PageResult.validate(page, size);
    return new PageResult<>(
        db
            .list(
                "SELECT * FROM audit_event ORDER BY created_at DESC,id DESC LIMIT ? OFFSET ?",
                size,
                page * size)
            .stream()
            .map(Db::camel)
            .toList(),
        page,
        size,
        db.count("SELECT COUNT(*) FROM audit_event"));
  }
}
