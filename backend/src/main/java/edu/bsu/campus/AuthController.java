package edu.bsu.campus;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.*;
import jakarta.servlet.http.*;
import jakarta.validation.Valid;
import java.util.*;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

@RestController
public class AuthController {
  private final Accounts accounts;
  private final Db db;

  public AuthController(Accounts accounts, Db db) {
    this.accounts = accounts;
    this.db = db;
  }

  @GetMapping("/health")
  public Map<String, String> health() {
    db.count("SELECT 1");
    return Map.of("status", "UP");
  }

  @GetMapping("/api/v1/auth/csrf")
  public Map<String, String> csrf(CsrfToken token) {
    return Map.of("headerName", token.getHeaderName(), "token", token.getToken());
  }

  @Operation(
      summary = "Sign in with form data; fetch a new CSRF token after success",
      requestBody =
          @io.swagger.v3.oas.annotations.parameters.RequestBody(
              content =
                  @Content(
                      mediaType = "application/x-www-form-urlencoded",
                      schema = @Schema(implementation = Requests.Login.class))))
  @PostMapping(value = "/api/v1/auth/login", consumes = "application/x-www-form-urlencoded")
  public Accounts.UserView login() {
    throw new IllegalStateException("Handled by Spring Security.");
  }

  @PostMapping("/api/v1/auth/logout")
  public void logout() {
    throw new IllegalStateException("Handled by Spring Security.");
  }

  @GetMapping("/api/v1/me")
  public Accounts.UserView me() {
    return accounts.view(Access.actor().id());
  }

  @PatchMapping("/api/v1/me/contact")
  public Accounts.UserView contacts(@Valid @RequestBody Requests.Contact input) {
    return accounts.contacts(input);
  }

  @PostMapping("/api/v1/auth/password")
  @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
  public void password(@Valid @RequestBody Requests.Password input, HttpServletRequest request) {
    accounts.password(input);
    if (request.getSession(false) != null) request.getSession(false).invalidate();
    SecurityContextHolder.clearContext();
  }

  @GetMapping("/api/v1/privacy-notice")
  public Map<String, Object> notice() {
    return Map.of(
        "version",
        "1.0",
        "purpose",
        "Academic administration and access to your educational records.",
        "collected",
        List.of(
            "Name",
            "Contact email and optional phone",
            "Student or employee number",
            "Class and department",
            "Enrollment and grades"),
        "sharing",
        "Teachers see only necessary roster and grade data for their assigned offerings. Administrators and registrars have documented role-based access.",
        "requests",
        "Sign in to export your data or submit a correction or erasure request. Academic record retention requires institutional review.");
  }

  @PostMapping("/api/v1/admin/users/{id}/reset-password")
  @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
  public void resetPassword(
      @PathVariable UUID id, @Valid @RequestBody Requests.ResetPassword input) {
    accounts.resetPassword(id, input);
  }

  @PatchMapping("/api/v1/admin/users/{id}/name")
  @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
  public void correctName(
      @PathVariable UUID id, @Valid @RequestBody Requests.NameCorrection input) {
    accounts.correctName(id, input);
  }

  @GetMapping("/api/v1/admin/users")
  @Operation(
      summary = "List accounts with dynamic personal-data masking",
      description =
          "Other accounts are masked by default. FULL requires an administrator and a purpose code; successful full reads are audited.")
  public PageResult<Map<String, Object>> users(
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size,
      @RequestParam(defaultValue = "DEFAULT") DataMasking.Disclosure disclosure,
      @RequestParam(required = false) DataMasking.Purpose purpose) {
    return accounts.list(page, size, disclosure, purpose);
  }

  @GetMapping("/api/v1/admin/users/{id}")
  @Operation(
      summary = "Read an account with dynamic personal-data masking",
      description =
          "ADMIN only. Other users' name, email and phone are masked by default. Use disclosure=FULL with a purpose for an audited full read. Self-service remains GET /api/v1/me.")
  public Accounts.UserView user(
      @PathVariable UUID id,
      @RequestParam(defaultValue = "DEFAULT") DataMasking.Disclosure disclosure,
      @RequestParam(required = false) DataMasking.Purpose purpose) {
    return accounts.adminView(id, disclosure, purpose);
  }

  @PostMapping("/api/v1/admin/users")
  @ResponseStatus(org.springframework.http.HttpStatus.CREATED)
  public Accounts.UserView create(@Valid @RequestBody Requests.NewAccount input) {
    return accounts.create(input);
  }

  @PatchMapping("/api/v1/admin/users/{id}/enabled")
  @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
  public void enabled(@PathVariable UUID id, @Valid @RequestBody Requests.Enabled input) {
    accounts.enabled(id, input.enabled());
  }
}
