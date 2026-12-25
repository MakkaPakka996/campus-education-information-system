package edu.bsu.campus;

import jakarta.validation.Valid;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class StudyController {
  private final Enrollments enrollments;
  private final Grades grades;

  public StudyController(Enrollments enrollments, Grades grades) {
    this.enrollments = enrollments;
    this.grades = grades;
  }

  @PostMapping("/offerings/{id}/enrollments")
  @ResponseStatus(HttpStatus.CREATED)
  public Map<String, Object> enroll(@PathVariable UUID id) {
    return enrollments.join(id);
  }

  @DeleteMapping("/me/enrollments/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void drop(@PathVariable UUID id) {
    enrollments.drop(id);
  }

  @GetMapping("/me/enrollments")
  public PageResult<Map<String, Object>> enrollments(
      @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
    return enrollments.mine(page, size);
  }

  @GetMapping("/offerings/{id}/roster")
  public PageResult<Map<String, Object>> roster(
      @PathVariable UUID id,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size,
      @RequestParam(defaultValue = "DEFAULT") DataMasking.Disclosure disclosure,
      @RequestParam(required = false) DataMasking.Purpose purpose) {
    return enrollments.roster(id, page, size, disclosure, purpose);
  }

  @PutMapping("/offerings/{id}/grades/{enrollmentId}")
  public Map<String, Object> grade(
      @PathVariable UUID id,
      @PathVariable UUID enrollmentId,
      @Valid @RequestBody Requests.Grade input) {
    return grades.save(id, enrollmentId, input);
  }

  @PostMapping("/offerings/{id}/grades/publish")
  public Map<String, Object> publish(@PathVariable UUID id) {
    return grades.publish(id);
  }

  @GetMapping("/offerings/{id}/grades")
  public PageResult<Map<String, Object>> gradebook(
      @PathVariable UUID id,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size,
      @RequestParam(defaultValue = "DEFAULT") DataMasking.Disclosure disclosure,
      @RequestParam(required = false) DataMasking.Purpose purpose) {
    return grades.offeringGrades(id, page, size, disclosure, purpose);
  }

  @GetMapping("/me/grades")
  public PageResult<Map<String, Object>> myGrades(
      @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
    return grades.studentGrades(Access.actor().id(), page, size);
  }

  @GetMapping("/academic/students/{id}/grades")
  public PageResult<Map<String, Object>> studentGrades(
      @PathVariable UUID id,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return grades.studentGrades(id, page, size);
  }

  @PostMapping("/academic/grades/{enrollmentId}/corrections")
  public Map<String, Object> correct(
      @PathVariable UUID enrollmentId, @Valid @RequestBody Requests.Correction input) {
    return grades.correct(enrollmentId, input);
  }

  @GetMapping("/grades/{enrollmentId}/history")
  public List<Map<String, Object>> history(@PathVariable UUID enrollmentId) {
    return grades.history(enrollmentId);
  }
}
