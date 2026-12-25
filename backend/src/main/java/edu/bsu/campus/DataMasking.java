package edu.bsu.campus;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Response-time masking. Resource authorization must succeed before a view is created. */
@Service
public class DataMasking {
  @Schema(
      description =
          "DEFAULT applies the viewer/subject/business-scope policy. FULL is an explicit ADMIN/REGISTRAR override, requires a purpose, and is audited. Record authorization is still required.")
  public enum Disclosure {
    DEFAULT,
    FULL
  }

  @Schema(
      description =
          "Fixed audit-purpose code for disclosure=FULL. It does not grant record access or prove that a business case has been approved.")
  public enum Purpose {
    ACCOUNT_SUPPORT,
    ACADEMIC_ADMINISTRATION,
    PRIVACY_REQUEST
  }

  @Schema(
      description =
          "Visibility of the structured personal fields in this response. MASKED values are display-only and must not be submitted as original data.")
  public enum Visibility {
    FULL,
    MASKED
  }

  public enum Scope {
    ACCOUNT,
    ACADEMIC,
    TEACHING
  }

  private final Audit audit;

  public DataMasking(Audit audit) {
    this.audit = audit;
  }

  public View view(Scope scope, Disclosure disclosure, Purpose purpose) {
    var actor = Access.actor();
    if (disclosure == Disclosure.FULL) {
      Access.roles(Access.Role.ADMIN, Access.Role.REGISTRAR);
      if (purpose == null)
        throw ApiException.bad("UNMASK_PURPOSE_REQUIRED", "Choose a purpose for full disclosure.");
    } else if (purpose != null) {
      throw ApiException.bad("UNMASK_PURPOSE_UNUSED", "A purpose requires disclosure=FULL.");
    }
    return new View(actor, scope, disclosure, purpose);
  }

  public View view(Scope scope) {
    return view(scope, Disclosure.DEFAULT, null);
  }

  /** One event per successful explicit full read; only fixed purpose codes and opaque IDs. */
  public void record(View view, String resourceType, Object resourceId) {
    if (view.disclosure() == Disclosure.FULL)
      audit.record(
          view.actor().id(), "PII_UNMASK_" + view.purpose().name(), resourceType, resourceId);
  }

  public record View(Access.Principal actor, Scope scope, Disclosure disclosure, Purpose purpose) {
    public Visibility visibility(UUID subject) {
      if (actor.id().equals(subject) || disclosure == Disclosure.FULL) return Visibility.FULL;
      if (scope != Scope.ACCOUNT && actor.role() == Access.Role.REGISTRAR) return Visibility.FULL;
      // TEACHING is used only after authorizeRoster has verified the assigned teacher.
      if (scope == Scope.TEACHING && actor.role() == Access.Role.TEACHER) return Visibility.FULL;
      return Visibility.MASKED;
    }

    public String name(UUID subject, String value) {
      return visibility(subject) == Visibility.FULL ? value : maskName(value);
    }

    public String email(UUID subject, String value) {
      return visibility(subject) == Visibility.FULL ? value : maskEmail(value);
    }

    public String number(UUID subject, String value) {
      return visibility(subject) == Visibility.FULL ? value : maskNumber(value);
    }

    public String phone(UUID subject, String value) {
      return visibility(subject) == Visibility.FULL ? value : maskPhone(value);
    }
  }

  static String maskName(String value) {
    if (value == null || value.isBlank()) return value;
    String stripped = value.strip();
    return stripped.codePointCount(0, stripped.length()) <= 1
        ? "***"
        : stripped.substring(0, stripped.offsetByCodePoints(0, 1)) + "***";
  }

  static String maskEmail(String value) {
    if (value == null || value.isBlank()) return value;
    int at = value.indexOf('@');
    if (at <= 0 || at != value.lastIndexOf('@') || at == value.length() - 1) return "***";
    String local = value.substring(0, at);
    return (local.codePointCount(0, local.length()) <= 1
            ? "***"
            : local.substring(0, local.offsetByCodePoints(0, 1)) + "***")
        + "@***";
  }

  static String maskNumber(String value) {
    if (value == null || value.isBlank()) return value;
    int count = value.codePointCount(0, value.length());
    return count <= 4 ? "****" : "****" + value.substring(value.offsetByCodePoints(0, count - 4));
  }

  static String maskPhone(String value) {
    if (value == null || value.isBlank()) return value;
    StringBuilder digits = new StringBuilder();
    value.codePoints().filter(Character::isDigit).forEach(digits::appendCodePoint);
    return digits.isEmpty() ? "****" : maskNumber(digits.toString());
  }

  /** Generated display placeholders are never valid replacement personal data. */
  static void requireClearInput(String... values) {
    for (String value : values)
      if (value != null && value.contains("***"))
        throw ApiException.bad(
            "MASKED_VALUE_NOT_ALLOWED", "Submit the original value, not a masking placeholder.");
  }
}
