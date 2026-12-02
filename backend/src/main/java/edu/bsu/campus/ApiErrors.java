package edu.bsu.campus;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import java.time.Instant;
import java.util.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public class ApiErrors {
  public record Error(
      String code, String message, List<String> fields, String requestId, Instant timestamp) {}

  public static Error error(
      HttpServletRequest req, String code, String message, List<String> fields) {
    return new Error(
        code, message, fields, String.valueOf(req.getAttribute("requestId")), Instant.now());
  }

  @ExceptionHandler(ApiException.class)
  ResponseEntity<Error> api(ApiException ex, HttpServletRequest req) {
    return ResponseEntity.status(ex.status).body(error(req, ex.code, ex.getMessage(), List.of()));
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  ResponseEntity<Error> validation(MethodArgumentNotValidException ex, HttpServletRequest req) {
    return ResponseEntity.badRequest()
        .body(
            error(
                req,
                "VALIDATION_ERROR",
                "Check the listed fields.",
                ex.getBindingResult().getFieldErrors().stream()
                    .map(e -> e.getField())
                    .distinct()
                    .toList()));
  }

  @ExceptionHandler({
    HttpMessageNotReadableException.class,
    MethodArgumentTypeMismatchException.class,
    ConstraintViolationException.class
  })
  ResponseEntity<Error> malformed(Exception ex, HttpServletRequest req) {
    return ResponseEntity.badRequest()
        .body(error(req, "INVALID_REQUEST", "Invalid request format or value.", List.of()));
  }

  @ExceptionHandler(DataIntegrityViolationException.class)
  ResponseEntity<Error> constraint(Exception ex, HttpServletRequest req) {
    return ResponseEntity.status(409)
        .body(
            error(
                req,
                "DATA_CONFLICT",
                "A unique value or related record conflicts with this operation.",
                List.of()));
  }

  @ExceptionHandler(org.springframework.web.ErrorResponseException.class)
  ResponseEntity<Error> framework(
      org.springframework.web.ErrorResponseException ex, HttpServletRequest req) {
    return ResponseEntity.status(ex.getStatusCode())
        .body(
            error(
                req,
                "HTTP_" + ex.getStatusCode().value(),
                "The HTTP request could not be processed.",
                List.of()));
  }

  @ExceptionHandler({
    org.springframework.web.servlet.resource.NoResourceFoundException.class,
    org.springframework.web.HttpRequestMethodNotSupportedException.class,
    org.springframework.web.HttpMediaTypeNotSupportedException.class,
    org.springframework.web.bind.MissingServletRequestParameterException.class
  })
  ResponseEntity<Error> protocol(Exception ex, HttpServletRequest req) {
    var response = (org.springframework.web.ErrorResponse) ex;
    return ResponseEntity.status(response.getStatusCode())
        .body(
            error(
                req,
                "HTTP_" + response.getStatusCode().value(),
                "Check the URL, HTTP method, content type and required parameters.",
                List.of()));
  }

  @ExceptionHandler(Exception.class)
  ResponseEntity<Error> unexpected(Exception ex, HttpServletRequest req) {
    // No exception messages or SQL parameters in client responses or application logs.
    org.slf4j.LoggerFactory.getLogger(ApiErrors.class)
        .error(
            "Request {} failed with {}",
            req.getAttribute("requestId"),
            ex.getClass().getSimpleName());
    return ResponseEntity.internalServerError()
        .body(error(req, "INTERNAL_ERROR", "The request could not be completed.", List.of()));
  }
}
