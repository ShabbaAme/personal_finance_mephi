package cli;

import static org.junit.jupiter.api.Assertions.*;

import core.Account;
import core.FinanceService;
import core.PasswordHasher;
import core.Store;
import infra.JsonFileStorage;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ConsoleCliTest {
  @TempDir Path directory;
  private static final Clock CLOCK =
      Clock.fixed(Instant.parse("2026-11-15T12:00:00Z"), ZoneOffset.UTC);
  private static final PasswordHasher HASHER =
      new PasswordHasher() {
        public String hash(char[] password) {
          return "test:" + new String(password);
        }

        public boolean verify(char[] password, String encoded) {
          return hash(password).equals(encoded);
        }
      };

  private record Result(int status, String output) {}

  private Result run(String commands) throws IOException {
    return run(commands, new JsonFileStorage(directory.resolve("accounts.json")));
  }

  private Result run(String commands, Store store) throws IOException {
    FinanceService service = new FinanceService(store, HASHER, CLOCK);
    StringWriter output = new StringWriter();
    int status =
        new ConsoleCli(
                service,
                new JsonFileStorage(directory.resolve("accounts.json")),
                new BufferedReader(new StringReader(commands)),
                new PrintWriter(output),
                directory.resolve("accounts.json"))
            .run();
    return new Result(status, output.toString());
  }

  private String signedIn() {
    return "register alice\npassword123\nlogin alice\npassword123\n";
  }

  @Test
  void tokenizerSupportsQuotesEscapesAndEmptyTokens() {
    assertEquals(
        List.of("expense", "Коммунальные услуги", "1500", "", "a b", "a\"b"),
        Tokenizer.tokenize("expense \"Коммунальные услуги\" 1500 '' a\\ b \"a\\\"b\""));
    assertEquals(List.of(), Tokenizer.tokenize("  \t "));
  }

  @ParameterizedTest
  @ValueSource(strings = {"\"unclosed", "a\\", "a\\x", "'bad"})
  void tokenizerRejectsMalformedInput(String input) {
    assertThrows(IllegalArgumentException.class, () -> Tokenizer.tokenize(input));
  }

  @Test
  void helpAndErrorsDoNotStopLoopAndEofPersists() throws Exception {
    Result result =
        run(
            "unknown\nhelp\n"
                + signedIn()
                + "category add income Зарплата\nincome Зарплата 100\nbalance\n");
    assertEquals(0, result.status());
    assertTrue(result.output().contains("Неизвестная команда"));
    assertTrue(result.output().contains("budget set"));
    assertTrue(result.output().contains("Баланс: 100.00"));
    assertEquals(
        1,
        new JsonFileStorage(directory.resolve("accounts.json"))
            .load()
            .get("alice")
            .wallet()
            .transactions()
            .size());
    assertTrue(
        run("login alice\npassword123\nbalance\nexit\n").output().contains("Баланс: 100.00"));
  }

  @Test
  void validationFailuresLeaveLedgerUntouchedAndContinue() throws Exception {
    Result result =
        run(
            signedIn()
                + "category add expense Еда\nexpense Еда -1\nexpense Еда 1.001\nexpense Еда 1e2\nexpense Еда 2 2026-02-30\nexpense Неизвестно 1\nexpense Еда 1,50\nstats expense - - Еда\nexit\n");
    assertEquals(0, result.status());
    assertTrue(result.output().contains("Итого: 1.50"));
    assertTrue(result.output().contains("Категория не найдена"));
    assertEquals(
        1,
        new JsonFileStorage(directory.resolve("accounts.json"))
            .load()
            .get("alice")
            .wallet()
            .transactions()
            .size());
  }

  @Test
  void importRequiresConfirmationAndExportsRoundTrip() throws Exception {
    Path snapshot = directory.resolve("snapshot.json");
    Result result =
        run(
            signedIn()
                + "category add income Зарплата\nincome Зарплата 100\nexport \""
                + snapshot
                + "\"\nincome Зарплата 50\nimport \""
                + snapshot
                + "\"\nнет\nbalance\nimport \""
                + snapshot
                + "\"\nда\nbalance\nexit\n");
    assertEquals(0, result.status());
    assertTrue(result.output().contains("Импорт отменён"));
    assertTrue(result.output().contains("Баланс: 150.00"));
    assertTrue(result.output().contains("Баланс: 100.00"));
    assertFalse(Files.readString(snapshot).contains("password"));
  }

  @Test
  void outputCannotReplaceStorage() throws Exception {
    Path store = directory.resolve("accounts.json");
    run(signedIn() + "exit\n");
    Result result =
        run(
            "login alice\npassword123\nexport \""
                + store
                + "\"\nreport - \""
                + store
                + "\"\nexit\n");
    assertEquals(0, result.status());
    assertTrue(result.output().contains("Нельзя использовать файл хранилища"));
    assertNotNull(new JsonFileStorage(store).load().get("alice"));
  }

  @Test
  void reportUsesClockAndNeverOverwritesExistingFile() throws Exception {
    Path report = directory.resolve("report.txt");
    Result result =
        run(
            signedIn()
                + "category add expense Еда\nbudget set Еда 100\nexpense Еда 80\nreport - \""
                + report
                + "\"\nreport - \""
                + report
                + "\"\nexit\n");
    assertEquals(0, result.status());
    assertTrue(Files.readString(report).contains("2026-11"));
    assertTrue(Files.readString(report).contains("20.00"));
    assertTrue(result.output().contains("80%"));
    assertTrue(result.output().contains("Файл уже существует"));
  }

  @Test
  void ioFailureReturnsNonzeroAndNeverReportsSuccessfulRegistration() throws Exception {
    Store broken =
        new Store() {
          public Map<String, Account> load() {
            return Map.of();
          }

          public void save(Map<String, Account> accounts) throws IOException {
            throw new IOException("disk unavailable");
          }
        };
    Result result = run("register alice\npassword123\nexit\n", broken);
    assertEquals(1, result.status());
    assertTrue(result.output().contains("disk unavailable"));
    assertFalse(result.output().contains("Регистрация завершена"));
  }

  @Test
  void eofDuringPasswordPromptExitsCleanly() throws Exception {
    Result result = run("register alice\n");
    assertEquals(0, result.status());
    assertTrue(new JsonFileStorage(directory.resolve("accounts.json")).load().isEmpty());
  }
}
