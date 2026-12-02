package edu.bsu.campus;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;

public final class Requests {
  public record NewAccount(
      @NotBlank @Pattern(regexp = "[a-zA-Z0-9_.-]{3,64}") String loginName,
      @NotNull Access.Role role,
      @NotBlank @Size(max = 100) String fullName,
      @NotBlank @Email @Size(max = 254) String email,
      @Size(max = 40) String phone,
      @NotNull @Size(min = 12, max = 128) String initialPassword) {}

  public record Login(@NotBlank String loginName, @NotBlank String password) {}

  public record Contact(
      @NotBlank @Email @Size(max = 254) String email, @Size(max = 40) String phone) {}

  public record Password(
      @NotBlank @Size(max = 128) String currentPassword,
      @NotNull @Size(min = 12, max = 128) String newPassword) {}

  public record ResetPassword(@NotNull @Size(min = 12, max = 128) String temporaryPassword) {}

  public record NameCorrection(@NotBlank @Size(max = 100) String fullName) {}

  public record Enabled(@NotNull Boolean enabled) {}

  public record Department(
      @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{2,32}") String code,
      @NotBlank @Size(max = 100) String name,
      boolean active) {}

  public record SchoolClass(
      @NotNull UUID departmentId,
      @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{2,32}") String code,
      @NotBlank @Size(max = 100) String name,
      @Min(2000) @Max(2100) int entryYear) {}

  public record Student(
      @NotNull UUID userId,
      @NotBlank @Pattern(regexp = "[A-Za-z0-9-]{2,32}") String studentNumber,
      @NotNull UUID classId) {}

  public record StudentUpdate(
      @NotNull UUID classId,
      @NotBlank @Pattern(regexp = "ACTIVE|GRADUATED|SUSPENDED") String status) {}

  public record Teacher(
      @NotNull UUID userId,
      @NotBlank @Pattern(regexp = "[A-Za-z0-9-]{2,32}") String employeeNumber,
      @NotNull UUID departmentId) {}

  public record Term(
      @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{2,32}") String code,
      @NotBlank @Size(max = 100) String name,
      @NotNull LocalDate startsOn,
      @NotNull LocalDate endsOn,
      @NotNull Instant enrollmentOpensAt,
      @NotNull Instant enrollmentClosesAt) {}

  public record Course(
      @NotNull UUID departmentId,
      @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{2,32}") String code,
      @NotBlank @Size(max = 150) String name,
      @NotNull @Size(max = 4000) String description,
      @NotNull @DecimalMin("0.5") @DecimalMax("30") @Digits(integer = 2, fraction = 1)
          BigDecimal credits,
      boolean active) {}

  public record Meeting(
      @Min(1) @Max(7) int weekday,
      @Min(1) @Max(12) int startPeriod,
      @Min(1) @Max(12) int endPeriod,
      @NotBlank @Size(max = 80) String room) {}

  public record Offering(
      @NotNull UUID courseId,
      @NotNull UUID termId,
      @NotNull UUID teacherId,
      @NotBlank @Size(max = 32) String section,
      @Min(1) @Max(1000) int capacity,
      @NotEmpty @Size(max = 10) List<@Valid Meeting> meetings) {}

  public record OfferingState(
      @NotBlank @Pattern(regexp = "OPEN|CLOSED|ARCHIVED") String status,
      @Min(0) int expectedVersion) {}

  public record OfferingEdit(
      @NotNull UUID teacherId,
      @Min(1) @Max(1000) int capacity,
      @NotEmpty @Size(max = 10) List<@Valid Meeting> meetings,
      @Min(0) int expectedVersion) {}

  public record Grade(
      @NotNull @DecimalMin("0") @DecimalMax("100") @Digits(integer = 3, fraction = 2)
          BigDecimal score,
      @Min(-1) int expectedVersion) {}

  public record Correction(
      @NotNull @DecimalMin("0") @DecimalMax("100") @Digits(integer = 3, fraction = 2)
          BigDecimal score,
      @NotBlank @Size(min = 5, max = 1000) String reason,
      @Min(0) int expectedVersion) {}

  public record Privacy(
      @NotBlank @Pattern(regexp = "CORRECTION|ERASURE") String type,
      @NotBlank @Size(max = 1000) String details) {}

  public record PrivacyResolution(
      @NotBlank @Pattern(regexp = "FULFILLED|REJECTED") String status,
      @NotBlank @Size(max = 1000) String response) {}

  private Requests() {}
}
