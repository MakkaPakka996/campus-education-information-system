package edu.bsu.campus;

import java.sql.*;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class Db {
  final JdbcTemplate jdbc;

  public Db(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public int update(String sql, Object... args) {
    return jdbc.update(sql, params(args));
  }

  public List<Map<String, Object>> list(String sql, Object... args) {
    return jdbc.queryForList(sql, params(args));
  }

  public Map<String, Object> one(String sql, Object... args) {
    return optional(sql, args).orElseThrow(ApiException::missing);
  }

  public Optional<Map<String, Object>> optional(String sql, Object... args) {
    return list(sql, args).stream().findFirst();
  }

  public long count(String sql, Object... args) {
    return Objects.requireNonNull(jdbc.queryForObject(sql, Long.class, params(args)));
  }

  private Object[] params(Object[] args) {
    return Arrays.stream(args)
        .map(v -> v instanceof Instant i ? OffsetDateTime.ofInstant(i, ZoneOffset.UTC) : v)
        .toArray();
  }

  public static UUID id(Map<String, Object> r, String key) {
    Object v = r.get(key);
    return v == null ? null : UUID.fromString(v.toString());
  }

  public static String str(Map<String, Object> r, String key) {
    Object v = r.get(key);
    return v == null ? null : v.toString();
  }

  public static int num(Map<String, Object> r, String key) {
    return ((Number) r.get(key)).intValue();
  }

  public static boolean bool(Map<String, Object> r, String key) {
    return (Boolean) r.get(key);
  }

  public static Instant time(Map<String, Object> r, String key) {
    Object v = r.get(key);
    if (v == null) return null;
    return v instanceof OffsetDateTime t ? t.toInstant() : ((Timestamp) v).toInstant();
  }

  public static LocalDate date(Map<String, Object> r, String key) {
    Object v = r.get(key);
    return v instanceof java.sql.Date d ? d.toLocalDate() : (LocalDate) v;
  }

  public static Map<String, Object> camel(Map<String, Object> r) {
    Map<String, Object> result = new LinkedHashMap<>();
    r.forEach(
        (key, value) -> {
          String[] bits = key.toLowerCase(Locale.ROOT).split("_");
          StringBuilder name = new StringBuilder(bits[0]);
          for (int i = 1; i < bits.length; i++)
            name.append(Character.toUpperCase(bits[i].charAt(0))).append(bits[i].substring(1));
          result.put(
              name.toString(),
              value instanceof Timestamp t
                  ? t.toInstant()
                  : value instanceof java.sql.Date d ? d.toLocalDate() : value);
        });
    return result;
  }
}
