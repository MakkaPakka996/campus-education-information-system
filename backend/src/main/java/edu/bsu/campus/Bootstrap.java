package edu.bsu.campus;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class Bootstrap implements ApplicationRunner {
  private final Accounts accounts;
  private final Db db;
  private final Environment env;
  private final Audit audit;

  public Bootstrap(Accounts accounts, Db db, Environment env, Audit audit) {
    this.accounts = accounts;
    this.db = db;
    this.env = env;
    this.audit = audit;
  }

  @Override
  @Transactional
  public void run(ApplicationArguments args) {
    String login = env.getProperty("app.bootstrap-login", "");
    if (login.isBlank()) return;
    if (db.count("SELECT COUNT(*) FROM app_user WHERE role='ADMIN'") > 0) return;
    String password = env.getProperty("app.bootstrap-password", "");
    if (!login.matches("[a-zA-Z0-9_.-]{3,64}") || password.length() < 12 || password.length() > 128)
      throw new IllegalStateException("Invalid bootstrap login or password length.");
    var id =
        accounts.insert(
            new Requests.NewAccount(
                login,
                Access.Role.ADMIN,
                "System Administrator",
                "admin@example.invalid",
                null,
                password),
            true);
    audit.record(null, "BOOTSTRAP_ADMIN", "USER", id);
    org.slf4j.LoggerFactory.getLogger(Bootstrap.class)
        .info(
            "Initial administrator created. Change its password before using academic endpoints.");
  }
}
