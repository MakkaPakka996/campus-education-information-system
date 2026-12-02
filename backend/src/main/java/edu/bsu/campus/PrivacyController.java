package edu.bsu.campus;

import jakarta.validation.Valid;
import java.util.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class PrivacyController {
  private final PrivacyService privacy;

  public PrivacyController(PrivacyService privacy) {
    this.privacy = privacy;
  }

  @GetMapping("/me/export")
  public ResponseEntity<Map<String, Object>> export() {
    return ResponseEntity.ok()
        .header("Content-Disposition", "attachment; filename=personal-data.json")
        .body(privacy.export());
  }

  @PostMapping("/me/privacy-requests")
  @ResponseStatus(HttpStatus.CREATED)
  public Map<String, Object> create(@Valid @RequestBody Requests.Privacy input) {
    return privacy.create(input);
  }

  @GetMapping("/me/privacy-requests")
  public PageResult<Map<String, Object>> mine(
      @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
    return privacy.requests(false, page, size);
  }

  @GetMapping("/admin/privacy-requests")
  public PageResult<Map<String, Object>> all(
      @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
    return privacy.requests(true, page, size);
  }

  @PostMapping("/admin/privacy-requests/{id}/resolution")
  public Map<String, Object> resolve(
      @PathVariable UUID id, @Valid @RequestBody Requests.PrivacyResolution input) {
    return privacy.resolve(id, input);
  }

  @GetMapping("/admin/audit-events")
  public PageResult<Map<String, Object>> audit(
      @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
    return privacy.audit(page, size);
  }
}
