package edu.bsu.campus;

import java.util.List;

public record PageResult<T>(List<T> items, int page, int size, long total) {
  public static void validate(int page, int size) {
    if (page < 0 || page > 10000 || size < 1 || size > 100)
      throw ApiException.bad("INVALID_PAGE", "Page must be 0–10000 and size 1–100.");
  }
}
