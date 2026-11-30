package infra;

import core.PasswordHasher;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.Objects;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

public final class Pbkdf2PasswordHasher implements PasswordHasher {
  private static final String PREFIX = "pbkdf2-sha256";
  private static final int ITERATIONS = 210_000;
  private static final int MIN_ITERATIONS = 100_000;
  private static final int MAX_ITERATIONS = 1_000_000;
  private static final int SALT_BYTES = 16;
  private static final int HASH_BYTES = 32;
  private static final int MAX_ENCODED_LENGTH = 160;
  private final SecureRandom random = new SecureRandom();

  @Override
  public String hash(char[] password) {
    Objects.requireNonNull(password, "password");
    byte[] salt = new byte[SALT_BYTES];
    random.nextBytes(salt);
    byte[] derived = derive(password, salt, ITERATIONS);
    try {
      Base64.Encoder encoder = Base64.getEncoder();
      return PREFIX
          + "$"
          + ITERATIONS
          + "$"
          + encoder.encodeToString(salt)
          + "$"
          + encoder.encodeToString(derived);
    } finally {
      Arrays.fill(derived, (byte) 0);
    }
  }

  @Override
  public boolean verify(char[] password, String encoded) {
    if (password == null || encoded == null || encoded.length() > MAX_ENCODED_LENGTH) {
      return false;
    }
    String[] parts = encoded.split("\\$", -1);
    if (parts.length != 4 || !PREFIX.equals(parts[0]) || !parts[1].matches("[1-9][0-9]{5,6}")) {
      return false;
    }
    int iterations;
    byte[] salt;
    byte[] expected;
    try {
      iterations = Integer.parseInt(parts[1]);
      if (iterations < MIN_ITERATIONS || iterations > MAX_ITERATIONS) {
        return false;
      }
      // Длины проверяются до декодирования и дорогой операции PBKDF2.
      if (parts[2].length() != 24 || parts[3].length() != 44) {
        return false;
      }
      salt = Base64.getDecoder().decode(parts[2]);
      expected = Base64.getDecoder().decode(parts[3]);
      if (salt.length != SALT_BYTES || expected.length != HASH_BYTES) {
        return false;
      }
      if (!Base64.getEncoder().encodeToString(salt).equals(parts[2])
          || !Base64.getEncoder().encodeToString(expected).equals(parts[3])) {
        return false;
      }
    } catch (IllegalArgumentException e) {
      return false;
    }
    byte[] actual = derive(password, salt, iterations);
    try {
      return MessageDigest.isEqual(expected, actual);
    } finally {
      Arrays.fill(actual, (byte) 0);
      Arrays.fill(expected, (byte) 0);
    }
  }

  private static byte[] derive(char[] password, byte[] salt, int iterations) {
    PBEKeySpec spec = new PBEKeySpec(password, salt, iterations, HASH_BYTES * 8);
    try {
      return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("PBKDF2WithHmacSHA256 недоступен в этой Java", e);
    } finally {
      spec.clearPassword();
    }
  }
}
