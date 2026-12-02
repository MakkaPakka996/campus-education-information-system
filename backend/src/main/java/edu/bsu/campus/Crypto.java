package edu.bsu.campus;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.*;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
public class Crypto {
  private final byte[] key, lookupKey;
  private final SecureRandom random = new SecureRandom();

  public Crypto(Environment env) {
    key = key(env.getProperty("app.encryption-key"));
    lookupKey = key(env.getProperty("app.lookup-key"));
    if (MessageDigest.isEqual(key, lookupKey))
      throw new IllegalStateException("Encryption and lookup keys must differ.");
  }

  private byte[] key(String value) {
    try {
      byte[] decoded = Base64.getDecoder().decode(value == null ? "" : value);
      if (decoded.length != 32) throw new IllegalArgumentException();
      return decoded;
    } catch (IllegalArgumentException ex) {
      throw new IllegalStateException(
          "Configure independent Base64-encoded 32-byte APP_ENCRYPTION_KEY and APP_LOOKUP_KEY.");
    }
  }

  public String encrypt(UUID owner, String field, String plaintext) {
    if (plaintext == null) return null;
    try {
      byte[] nonce = new byte[12];
      random.nextBytes(nonce);
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(
          Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
      cipher.updateAAD(aad(owner, field));
      byte[] body = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
      byte[] combined = new byte[nonce.length + body.length];
      System.arraycopy(nonce, 0, combined, 0, 12);
      System.arraycopy(body, 0, combined, 12, body.length);
      return "v1:" + Base64.getEncoder().encodeToString(combined);
    } catch (GeneralSecurityException ex) {
      throw new IllegalStateException("Encryption failed.");
    }
  }

  public String decrypt(UUID owner, String field, String ciphertext) {
    if (ciphertext == null) return null;
    try {
      if (!ciphertext.startsWith("v1:")) throw new IllegalArgumentException();
      byte[] raw = Base64.getDecoder().decode(ciphertext.substring(3));
      if (raw.length < 28) throw new IllegalArgumentException();
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(
          Cipher.DECRYPT_MODE,
          new SecretKeySpec(key, "AES"),
          new GCMParameterSpec(128, Arrays.copyOfRange(raw, 0, 12)));
      cipher.updateAAD(aad(owner, field));
      return new String(
          cipher.doFinal(Arrays.copyOfRange(raw, 12, raw.length)), StandardCharsets.UTF_8);
    } catch (GeneralSecurityException | IllegalArgumentException ex) {
      throw new IllegalStateException("Encrypted field authentication failed.");
    }
  }

  private byte[] aad(UUID owner, String field) {
    return ("campus:v1:" + owner + ":" + field).getBytes(StandardCharsets.UTF_8);
  }

  public String lookup(String purpose, String value) {
    try {
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(new SecretKeySpec(lookupKey, "HmacSHA256"));
      return HexFormat.of()
          .formatHex(
              mac.doFinal(
                  (purpose + ":" + value.strip().toLowerCase(Locale.ROOT))
                      .getBytes(StandardCharsets.UTF_8)));
    } catch (GeneralSecurityException ex) {
      throw new IllegalStateException("Lookup digest failed.");
    }
  }
}
