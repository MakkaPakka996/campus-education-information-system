package edu.bsu.campus;

import java.time.Instant;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
public class RateLimiter {
  private final Db db;
  private final Crypto crypto;

  public RateLimiter(Db db, Crypto crypto) {
    this.db = db;
    this.crypto = crypto;
  }

  public boolean allow(String scope, String value, int maximum, int seconds) {
    String key = crypto.lookup("rate:" + scope, value);
    long window = Instant.now().getEpochSecond() / seconds * seconds;
    if (db.update(
            "UPDATE rate_bucket SET hits=hits+1 WHERE bucket_key=? AND window_start=? AND hits<?",
            key,
            window,
            maximum)
        == 1) return true;
    if (db.count(
            "SELECT COUNT(*) FROM rate_bucket WHERE bucket_key=? AND window_start=?", key, window)
        > 0) return false;
    try {
      db.update("INSERT INTO rate_bucket(bucket_key,window_start,hits) VALUES(?,?,1)", key, window);
      return true;
    } catch (DuplicateKeyException ex) {
      return db.update(
              "UPDATE rate_bucket SET hits=hits+1 WHERE bucket_key=? AND window_start=? AND hits<?",
              key,
              window,
              maximum)
          == 1;
    }
  }

  @Scheduled(fixedDelay = 3600000)
  public void cleanup() {
    db.update(
        "DELETE FROM rate_bucket WHERE window_start<?",
        Instant.now().minusSeconds(86400).getEpochSecond());
  }
}
