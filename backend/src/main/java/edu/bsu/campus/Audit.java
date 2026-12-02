package edu.bsu.campus;

import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class Audit {
  private final Db db;

  public Audit(Db db) {
    this.db = db;
  }

  public void record(UUID actor, String action, String type, Object id) {
    event(actor, action, type, id, "SUCCESS");
  }

  public void event(UUID actor, String action, String type, Object id, String outcome) {
    db.update(
        "INSERT INTO audit_event(actor_id,action,resource_type,resource_id,outcome,created_at) VALUES(?,?,?,?,?,?)",
        actor,
        action,
        type,
        id == null ? null : id.toString(),
        outcome,
        Instant.now());
  }
}
