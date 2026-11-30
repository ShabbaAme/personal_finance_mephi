package infra;

import static org.junit.jupiter.api.Assertions.*;
import static support.TestSupport.password;

import java.util.Arrays;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class Pbkdf2PasswordHasherTest {
  final Pbkdf2PasswordHasher hasher = new Pbkdf2PasswordHasher();

  @Test
  void samePasswordGetsDifferentRandomSaltsAndBothHashesVerify() {
    char[] password = password();
    try {
      String first = hasher.hash(password);
      String second = hasher.hash(password);
      assertNotEquals(first, second);
      String[] one = first.split("\\$");
      String[] two = second.split("\\$");
      assertEquals("pbkdf2-sha256", one[0]);
      assertTrue(Integer.parseInt(one[1]) >= 100_000);
      assertEquals(16, Base64.getDecoder().decode(one[2]).length);
      assertEquals(32, Base64.getDecoder().decode(one[3]).length);
      assertNotEquals(one[2], two[2]);
      assertTrue(hasher.verify(password, first));
      assertTrue(hasher.verify(password, second));
      assertFalse(first.contains("secret-123"));
    } finally {
      Arrays.fill(password, '\0');
    }
  }

  @Test
  void correctUnicodePasswordVerifiesButWrongPasswordDoesNot() {
    char[] correct = "Секрет-🔐-123".toCharArray();
    char[] wrong = "Секрет-🔐-124".toCharArray();
    try {
      String encoded = hasher.hash(correct);
      assertTrue(hasher.verify(correct, encoded));
      assertFalse(hasher.verify(wrong, encoded));
      assertFalse(hasher.verify(null, encoded));
    } finally {
      Arrays.fill(correct, '\0');
      Arrays.fill(wrong, '\0');
    }
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(
      strings = {
        "plain-password",
        "pbkdf2-sha256$210000",
        "other$210000$a$b",
        "pbkdf2-sha256$99999$a$b",
        "pbkdf2-sha256$1000001$a$b",
        "pbkdf2-sha256$-210000$a$b",
        "pbkdf2-sha256$0210000$a$b",
        "pbkdf2-sha256$not-a-number$a$b",
        "pbkdf2-sha256$210000$!!!!!!!!!!!!!!!!!!!!!!!!$!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!"
      })
  void malformedOrUnsafeEncodingsAreRejectedWithoutThrowing(String encoded) {
    char[] password = password();
    try {
      assertFalse(hasher.verify(password, encoded));
    } finally {
      Arrays.fill(password, '\0');
    }
  }

  @Test
  void rejectsOversizedAndTamperedHashes() {
    char[] password = password();
    try {
      assertFalse(hasher.verify(password, "x".repeat(161)));
      String encoded = hasher.hash(password);
      String[] parts = encoded.split("\\$");
      byte[] hash = Base64.getDecoder().decode(parts[3]);
      hash[0] ^= 1;
      parts[3] = Base64.getEncoder().encodeToString(hash);
      assertFalse(hasher.verify(password, String.join("$", parts)));
    } finally {
      Arrays.fill(password, '\0');
    }
  }
}
