package edu.bsu.campus;

import org.flywaydb.core.Flyway;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class CampusApplication {
  public static void main(String[] args) {
    if (args.length == 1 && args[0].equals("migrate")) {
      Flyway.configure()
          .dataSource(
              required("MIGRATION_URL"), required("MIGRATION_USER"), required("MIGRATION_PASSWORD"))
          .locations("classpath:db/migration/common", "classpath:db/migration/postgresql")
          .load()
          .migrate();
      return;
    }
    SpringApplication.run(CampusApplication.class, args);
  }

  private static String required(String key) {
    String value = System.getenv(key);
    if (value == null || value.isBlank()) throw new IllegalStateException("Missing " + key);
    return value;
  }
}
