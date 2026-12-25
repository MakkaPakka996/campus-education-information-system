package edu.bsu.campus;

import jakarta.validation.Valid;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class AcademicController {
  private final Catalog catalog;

  public AcademicController(Catalog catalog) {
    this.catalog = catalog;
  }

  @GetMapping("/academic/{kind:departments|classes|terms|courses}")
  public PageResult<Map<String, Object>> list(
      @PathVariable String kind,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return catalog.list(kind, page, size);
  }

  @PostMapping("/academic/departments")
  @ResponseStatus(HttpStatus.CREATED)
  public Map<String, Object> department(@Valid @RequestBody Requests.Department input) {
    return catalog.department(null, input);
  }

  @PutMapping("/academic/departments/{id}")
  public Map<String, Object> department(
      @PathVariable UUID id, @Valid @RequestBody Requests.Department input) {
    return catalog.department(id, input);
  }

  @PostMapping("/academic/classes")
  @ResponseStatus(HttpStatus.CREATED)
  public Map<String, Object> schoolClass(@Valid @RequestBody Requests.SchoolClass input) {
    return catalog.schoolClass(input);
  }

  @PostMapping("/academic/terms")
  @ResponseStatus(HttpStatus.CREATED)
  public Map<String, Object> term(@Valid @RequestBody Requests.Term input) {
    return catalog.term(input);
  }

  @PostMapping("/academic/courses")
  @ResponseStatus(HttpStatus.CREATED)
  public Map<String, Object> course(@Valid @RequestBody Requests.Course input) {
    return catalog.course(null, input);
  }

  @PutMapping("/academic/courses/{id}")
  public Map<String, Object> course(
      @PathVariable UUID id, @Valid @RequestBody Requests.Course input) {
    return catalog.course(id, input);
  }

  @GetMapping("/academic/accounts")
  public PageResult<Map<String, Object>> availableAccounts(
      @RequestParam Access.Role role,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size,
      @RequestParam(defaultValue = "DEFAULT") DataMasking.Disclosure disclosure,
      @RequestParam(required = false) DataMasking.Purpose purpose) {
    return catalog.availableAccounts(role, page, size, disclosure, purpose);
  }

  @PostMapping("/academic/students")
  @ResponseStatus(HttpStatus.CREATED)
  public Map<String, Object> student(@Valid @RequestBody Requests.Student input) {
    return catalog.student(input);
  }

  @PatchMapping("/academic/students/{id}")
  public Map<String, Object> student(
      @PathVariable UUID id, @Valid @RequestBody Requests.StudentUpdate input) {
    return catalog.updateStudent(id, input);
  }

  @GetMapping("/academic/students")
  public PageResult<Map<String, Object>> students(
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size,
      @RequestParam(defaultValue = "DEFAULT") DataMasking.Disclosure disclosure,
      @RequestParam(required = false) DataMasking.Purpose purpose) {
    return catalog.profiles(true, page, size, disclosure, purpose);
  }

  @GetMapping("/academic/students/{id}")
  public Map<String, Object> student(
      @PathVariable UUID id,
      @RequestParam(defaultValue = "DEFAULT") DataMasking.Disclosure disclosure,
      @RequestParam(required = false) DataMasking.Purpose purpose) {
    return catalog.studentView(id, disclosure, purpose);
  }

  @PostMapping("/academic/teachers")
  @ResponseStatus(HttpStatus.CREATED)
  public Map<String, Object> teacher(@Valid @RequestBody Requests.Teacher input) {
    return catalog.teacher(input);
  }

  @GetMapping("/academic/teachers")
  public PageResult<Map<String, Object>> teachers(
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size,
      @RequestParam(defaultValue = "DEFAULT") DataMasking.Disclosure disclosure,
      @RequestParam(required = false) DataMasking.Purpose purpose) {
    return catalog.profiles(false, page, size, disclosure, purpose);
  }

  @GetMapping("/academic/teachers/{id}")
  public Map<String, Object> teacher(
      @PathVariable UUID id,
      @RequestParam(defaultValue = "DEFAULT") DataMasking.Disclosure disclosure,
      @RequestParam(required = false) DataMasking.Purpose purpose) {
    return catalog.teacherView(id, disclosure, purpose);
  }

  @PostMapping("/offerings")
  @ResponseStatus(HttpStatus.CREATED)
  public Map<String, Object> offering(@Valid @RequestBody Requests.Offering input) {
    return catalog.offering(input);
  }

  @PutMapping("/offerings/{id}")
  public Map<String, Object> offering(
      @PathVariable UUID id, @Valid @RequestBody Requests.OfferingEdit input) {
    return catalog.editOffering(id, input);
  }

  @DeleteMapping("/offerings/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void remove(@PathVariable UUID id) {
    catalog.removeDraft(id);
  }

  @PostMapping("/offerings/{id}/state")
  public Map<String, Object> state(
      @PathVariable UUID id, @Valid @RequestBody Requests.OfferingState input) {
    return catalog.transition(id, input);
  }

  @GetMapping("/offerings")
  public PageResult<Map<String, Object>> offerings(
      @RequestParam(required = false) UUID termId,
      @RequestParam(defaultValue = "false") boolean mine,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return catalog.offerings(termId, mine, page, size);
  }

  @GetMapping("/offerings/{id}")
  public Map<String, Object> offering(@PathVariable UUID id) {
    return catalog.offeringView(id);
  }
}
