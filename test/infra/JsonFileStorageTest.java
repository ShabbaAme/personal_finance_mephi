package infra;

import static org.junit.jupiter.api.Assertions.*;
import static support.TestSupport.*;

import core.*;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class JsonFileStorageTest {
  @TempDir Path directory;

  private Path file() {
    return directory.resolve("nested/accounts.json");
  }

  private final Map<String, Account> fixture = Map.of("alice", new Account("hash", sampleWallet()));

  private Map<String, Account> accounts() {
    return fixture;
  }

  @Test
  void missingStoreIsEmptyWithoutCreatingFile() throws IOException {
    assertEquals(Map.of(), new JsonFileStorage(file()).load());
    assertFalse(Files.exists(file()));
  }

  @Test
  void savesAndReloadsWholeWalletExactly() throws IOException {
    new JsonFileStorage(file()).save(accounts());
    assertEquals(accounts(), new JsonFileStorage(file()).load());
    String json = Files.readString(file());
    assertTrue(json.contains("2025-02-28"));
    assertTrue(json.contains("2025-02"));
    assertTrue(json.contains("Еда"));
  }

  @Test
  void repeatedSaveReplacesPreviousAccountsAndLeavesNoTemporaryFiles() throws IOException {
    var store = new JsonFileStorage(file());
    store.save(accounts());
    store.save(Map.of("bob", new Account("other-hash", Wallet.empty())));
    assertEquals(Map.of("bob", new Account("other-hash", Wallet.empty())), store.load());
    try (var paths = Files.list(file().getParent())) {
      assertEquals(java.util.List.of(file()), paths.toList());
    }
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "",
        "{bad",
        "null",
        "[]",
        "{\"version\":2,\"accounts\":{}}",
        "{\"version\":1,\"accounts\":null}",
        "{\"version\":1}",
        "{\"version\":1,\"accounts\":{},\"unknown\":true}",
        "{\"version\":1,\"version\":1,\"accounts\":{}}",
        "{\"version\":1,\"accounts\":{}} {}",
        "{\"version\":1.5,\"accounts\":{}}"
      })
  void corruptedStoreIsRejectedAndNeverReset(String json) throws IOException {
    Files.createDirectories(file().getParent());
    Files.writeString(file(), json);
    assertThrows(IOException.class, () -> new JsonFileStorage(file()).load());
    assertEquals(json, Files.readString(file()));
  }

  @Test
  void invalidSavePreservesPreviousBytes() throws IOException {
    var store = new JsonFileStorage(file());
    store.save(accounts());
    byte[] before = Files.readAllBytes(file());
    assertThrows(
        IOException.class, () -> store.save(Map.of("!", new Account("hash", Wallet.empty()))));
    assertArrayEquals(before, Files.readAllBytes(file()));
    assertEquals(accounts(), store.load());
  }

  @Test
  void actualFilesystemFailureDoesNotLeaveTemporaryFiles() throws IOException {
    Path target = directory.resolve("nonempty-directory");
    Files.createDirectory(target);
    Files.writeString(target.resolve("keep"), "untouched");
    assertThrows(IOException.class, () -> new JsonFileStorage(target).save(accounts()));
    assertEquals("untouched", Files.readString(target.resolve("keep")));
    try (var paths = Files.list(directory)) {
      assertEquals(1, paths.count());
    }
  }

  @Test
  void transfersPersistAndReloadForBothAccountsWithRealPasswords() throws IOException {
    var hasher = new Pbkdf2PasswordHasher();
    try (var service = new FinanceService(new JsonFileStorage(file()), hasher, CLOCK)) {
      service.register("alice", password());
      service.register("bob", password());
      service.login("alice", password());
      service.addCategory(OperationType.INCOME, "Salary");
      service.addTransaction(OperationType.INCOME, "Salary", money("100"), DATE, "");
      service.transfer("bob", money("30"), DATE, "shared");
    }
    try (var service = new FinanceService(new JsonFileStorage(file()), hasher, CLOCK)) {
      service.login("bob", password());
      assertEquals(money("30"), service.balance());
      var incoming = service.wallet().transactions().getFirst();
      service.logout();
      service.login("alice", password());
      var outgoing = service.wallet().transactions().getLast();
      assertEquals(money("70"), service.balance());
      assertEquals(outgoing.transferId(), incoming.transferId());
      assertEquals("alice", incoming.counterparty());
      assertEquals("bob", outgoing.counterparty());
      assertFalse(Files.readString(file()).contains("secret-123"));
    }
  }

  @Test
  void corruptedFilePreventsServiceConstructionWithoutOverwritingIt() throws IOException {
    Files.createDirectories(file().getParent());
    Files.writeString(file(), "corrupt");
    assertThrows(
        IOException.class,
        () -> new FinanceService(new JsonFileStorage(file()), new Pbkdf2PasswordHasher(), CLOCK));
    assertEquals("corrupt", Files.readString(file()));
  }
}
