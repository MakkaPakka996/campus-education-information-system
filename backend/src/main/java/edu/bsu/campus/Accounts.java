package edu.bsu.campus;

import static edu.bsu.campus.Db.*;

import java.time.Instant;
import java.util.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Accounts {
  private final Db db;
  private final Crypto crypto;
  private final PasswordEncoder passwords;
  private final Audit audit;
  private final DataMasking masking;

  public Accounts(
      Db db, Crypto crypto, PasswordEncoder passwords, Audit audit, DataMasking masking) {
    this.db = db;
    this.crypto = crypto;
    this.passwords = passwords;
    this.audit = audit;
    this.masking = masking;
  }

  public record UserView(
      UUID id,
      String loginName,
      Access.Role role,
      boolean enabled,
      boolean mustChangePassword,
      String fullName,
      String email,
      String phone,
      DataMasking.Visibility dataVisibility) {}

  public Optional<Map<String, Object>> login(String loginName) {
    return db.optional(
        "SELECT * FROM app_user WHERE login_name=?", loginName.strip().toLowerCase(Locale.ROOT));
  }

  public Map<String, Object> raw(UUID id) {
    return db.one("SELECT * FROM app_user WHERE id=?", id);
  }

  public Access.Principal principal(UUID id) {
    var r = raw(id);
    if (!bool(r, "enabled")) throw ApiException.forbidden();
    return new Access.Principal(
        id,
        Access.Role.valueOf(str(r, "role")),
        ((Number) r.get("auth_version")).longValue(),
        bool(r, "must_change_password"));
  }

  public String fullName(UUID id) {
    var r = raw(id);
    return crypto.decrypt(id, "name", str(r, "name_cipher"));
  }

  public UserView view(UUID id) {
    var actor = Access.actor();
    if (!actor.id().equals(id) && actor.role() != Access.Role.ADMIN) throw ApiException.forbidden();
    return view(id, masking.view(DataMasking.Scope.ACCOUNT));
  }

  private UserView view(UUID id, DataMasking.View display) {
    var r = raw(id);
    return new UserView(
        id,
        str(r, "login_name"),
        Access.Role.valueOf(str(r, "role")),
        bool(r, "enabled"),
        bool(r, "must_change_password"),
        display.name(id, crypto.decrypt(id, "name", str(r, "name_cipher"))),
        display.email(id, crypto.decrypt(id, "email", str(r, "email_cipher"))),
        display.phone(id, crypto.decrypt(id, "phone", str(r, "phone_cipher"))),
        display.visibility(id));
  }

  @Transactional
  public UserView adminView(
      UUID id, DataMasking.Disclosure disclosure, DataMasking.Purpose purpose) {
    Access.roles(Access.Role.ADMIN);
    var display = masking.view(DataMasking.Scope.ACCOUNT, disclosure, purpose);
    var result = view(id, display);
    masking.record(display, "USER", id);
    return result;
  }

  @Transactional
  public UserView create(Requests.NewAccount input) {
    var actor = Access.roles(Access.Role.ADMIN);
    UUID id = insert(input, true);
    audit.record(actor.id(), "USER_CREATE", "USER", id);
    return view(id);
  }

  UUID insert(Requests.NewAccount input, boolean mustChange) {
    DataMasking.requireClearInput(input.fullName(), input.email(), input.phone());
    UUID id = UUID.randomUUID();
    String email = input.email().strip().toLowerCase(Locale.ROOT);
    db.update(
        "INSERT INTO app_user(id,login_name,role,enabled,must_change_password,auth_version,password_hash,name_cipher,email_cipher,email_lookup,phone_cipher,created_at) VALUES(?,?,?,TRUE,?,0,?,?,?,?,?,?)",
        id,
        input.loginName().strip().toLowerCase(Locale.ROOT),
        input.role().name(),
        mustChange,
        passwords.encode(input.initialPassword()),
        crypto.encrypt(id, "name", input.fullName().strip()),
        crypto.encrypt(id, "email", email),
        crypto.lookup("email", email),
        crypto.encrypt(id, "phone", input.phone()),
        Instant.now());
    return id;
  }

  @Transactional
  public PageResult<Map<String, Object>> list(
      int page, int size, DataMasking.Disclosure disclosure, DataMasking.Purpose purpose) {
    Access.roles(Access.Role.ADMIN);
    var display = masking.view(DataMasking.Scope.ACCOUNT, disclosure, purpose);
    PageResult.validate(page, size);
    var rows =
        db.list(
            "SELECT id,login_name,role,enabled,must_change_password,name_cipher FROM app_user ORDER BY login_name LIMIT ? OFFSET ?",
            size,
            page * size);
    var items =
        rows.stream()
            .map(
                r -> {
                  UUID id = id(r, "id");
                  Map<String, Object> item = camel(r);
                  item.remove("nameCipher");
                  item.put(
                      "fullName",
                      display.name(id, crypto.decrypt(id, "name", str(r, "name_cipher"))));
                  item.put("dataVisibility", display.visibility(id));
                  return item;
                })
            .toList();
    var result = new PageResult<>(items, page, size, db.count("SELECT COUNT(*) FROM app_user"));
    masking.record(display, "USER_LIST", null);
    return result;
  }

  @Transactional
  public void enabled(UUID id, boolean enabled) {
    var actor = Access.roles(Access.Role.ADMIN);
    var target = raw(id);
    if (str(target, "role").equals("ADMIN"))
      throw ApiException.conflict(
          "PROTECTED_ADMIN", "Administrator accounts cannot be disabled through this endpoint.");
    db.update("UPDATE app_user SET enabled=?,auth_version=auth_version+1 WHERE id=?", enabled, id);
    db.update("DELETE FROM spring_session WHERE principal_name=?", id.toString());
    audit.record(actor.id(), enabled ? "USER_ENABLE" : "USER_DISABLE", "USER", id);
  }

  @Transactional
  public void resetPassword(UUID id, Requests.ResetPassword input) {
    var actor = Access.roles(Access.Role.ADMIN);
    var target = db.one("SELECT * FROM app_user WHERE id=? FOR UPDATE", id);
    if (str(target, "role").equals("ADMIN"))
      throw ApiException.conflict(
          "PROTECTED_ADMIN", "Use the administrator's own password change workflow.");
    db.update(
        "UPDATE app_user SET password_hash=?,must_change_password=TRUE,auth_version=auth_version+1 WHERE id=?",
        passwords.encode(input.temporaryPassword()),
        id);
    db.update("DELETE FROM spring_session WHERE principal_name=?", id.toString());
    audit.record(actor.id(), "PASSWORD_RESET", "USER", id);
  }

  @Transactional
  public void correctName(UUID id, Requests.NameCorrection input) {
    var actor = Access.roles(Access.Role.ADMIN);
    DataMasking.requireClearInput(input.fullName());
    db.one("SELECT id FROM app_user WHERE id=? FOR UPDATE", id);
    db.update(
        "UPDATE app_user SET name_cipher=? WHERE id=?",
        crypto.encrypt(id, "name", input.fullName().strip()),
        id);
    // The verified supporting reason belongs in the encrypted privacy request; never copy it into
    // audit logs.
    audit.record(actor.id(), "NAME_CORRECT", "USER", id);
  }

  @Transactional
  public UserView contacts(Requests.Contact input) {
    UUID id = Access.actor().id();
    DataMasking.requireClearInput(input.email(), input.phone());
    String email = input.email().strip().toLowerCase(Locale.ROOT);
    db.update(
        "UPDATE app_user SET email_cipher=?,email_lookup=?,phone_cipher=? WHERE id=?",
        crypto.encrypt(id, "email", email),
        crypto.lookup("email", email),
        crypto.encrypt(id, "phone", input.phone()),
        id);
    audit.record(id, "CONTACT_UPDATE", "USER", id);
    return view(id);
  }

  @Transactional
  public void password(Requests.Password input) {
    UUID id = Access.actor().id();
    var user = db.one("SELECT * FROM app_user WHERE id=? FOR UPDATE", id);
    if (!passwords.matches(input.currentPassword(), str(user, "password_hash")))
      throw ApiException.bad("INVALID_CURRENT_PASSWORD", "The current password is incorrect.");
    if (input.currentPassword().equals(input.newPassword()))
      throw ApiException.bad("PASSWORD_UNCHANGED", "Choose a different password.");
    db.update(
        "UPDATE app_user SET password_hash=?,must_change_password=FALSE,auth_version=auth_version+1 WHERE id=?",
        passwords.encode(input.newPassword()),
        id);
    db.update("DELETE FROM spring_session WHERE principal_name=?", id.toString());
    audit.record(id, "PASSWORD_CHANGE", "USER", id);
  }
}
