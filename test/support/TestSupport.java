package support;

import core.*;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Test-only doubles; production integration tests use the real JSON store and PBKDF2. */
public final class TestSupport {
  public static final Clock CLOCK =
      Clock.fixed(Instant.parse("2025-02-28T23:59:59Z"), ZoneOffset.UTC);
  public static final LocalDate DATE = LocalDate.of(2025, 2, 28);
  public static final YearMonth MONTH = YearMonth.of(2025, 2);

  private TestSupport() {}

  public static BigDecimal money(String value) {
    return new BigDecimal(value).setScale(2);
  }

  public static char[] password() {
    return "secret-123".toCharArray();
  }

  public static Category category(String name, OperationType type) {
    return new Category(UUID.randomUUID(), name, type);
  }

  public static Transaction transaction(Category category, String amount) {
    return new Transaction(
        UUID.randomUUID(), category.type(), category.id(), money(amount), DATE, "note", null, null);
  }

  public static Wallet sampleWallet() {
    Category income = category("Зарплата", OperationType.INCOME);
    Category expense = category("Еда", OperationType.EXPENSE);
    return new Wallet(
        List.of(income, expense),
        List.of(transaction(income, "63000"), transaction(expense, "8300")),
        List.of(new Budget(expense.id(), MONTH, money("10000"))));
  }

  public static final class FakeStore implements Store {
    public Map<String, Account> saved = new LinkedHashMap<>();
    public boolean saveFail;
    public boolean loadFail;
    public int saves;

    @Override
    public Map<String, Account> load() throws IOException {
      if (loadFail) throw new IOException("injected load failure");
      return new LinkedHashMap<>(saved);
    }

    @Override
    public void save(Map<String, Account> accounts) throws IOException {
      if (saveFail) throw new IOException("injected save failure");
      saved = new LinkedHashMap<>(accounts);
      saves++;
    }
  }

  public static final class FakePasswordHasher implements PasswordHasher {
    @Override
    public String hash(char[] password) {
      return "test-only:" + new String(password);
    }

    @Override
    public boolean verify(char[] password, String encoded) {
      return hash(password).equals(encoded);
    }
  }
}
