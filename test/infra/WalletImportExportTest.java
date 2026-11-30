package infra;

import static org.junit.jupiter.api.Assertions.*;
import static support.TestSupport.*;

import core.*;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import support.TestSupport.FakePasswordHasher;
import support.TestSupport.FakeStore;

class WalletImportExportTest {
  @TempDir Path directory;
  JsonFileStorage storage;

  @org.junit.jupiter.api.BeforeEach
  void setUp() {
    storage = new JsonFileStorage(directory.resolve("accounts.json"));
  }

  private Path file() {
    return directory.resolve("wallet.json");
  }

  @Test
  void snapshotRoundTripPreservesDecimalsDatesBudgetsAndUnicode() throws IOException {
    var expected = sampleWallet();
    storage.exportWallet(expected, file());
    assertEquals(expected, storage.importWallet(file()));
    String json = Files.readString(file());
    assertTrue(json.contains("63000.00"));
    assertTrue(json.contains("Зарплата"));
    assertFalse(json.contains("passwordHash"));
    assertFalse(json.contains("accounts"));
  }

  @Test
  void exportRefusesToOverwriteExistingFile() throws IOException {
    Files.writeString(file(), "keep");
    assertThrows(IOException.class, () -> storage.exportWallet(sampleWallet(), file()));
    assertEquals("keep", Files.readString(file()));
  }

  @Test
  void emptyWalletAndNewParentDirectoriesRoundTrip() throws IOException {
    Path nested = directory.resolve("new/sub/wallet.json");
    storage.exportWallet(Wallet.empty(), nested);
    assertEquals(Wallet.empty(), storage.importWallet(nested));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{broken",
        "null",
        "{\"version\":2,\"wallet\":{}}",
        "{\"version\":1,\"wallet\":null}",
        "{\"version\":1,\"wallet\":{\"categories\":[],\"transactions\":[],\"budgets\":[]},\"unknown\":0}",
        "{\"version\":1,\"wallet\":{\"categories\":[],\"transactions\":[],\"budgets\":[],\"unknown\":0}}",
        "{\"version\":1,\"wallet\":{\"categories\":[]}}"
      })
  void rejectsMalformedMissingUnknownAndUnsupportedSnapshots(String json) throws IOException {
    Files.writeString(file(), json);
    assertThrows(IOException.class, () -> storage.importWallet(file()));
    assertEquals(json, Files.readString(file()));
  }

  @Test
  void rejectsDanglingCategoryReferenceBeforeServiceReplacement() throws IOException {
    storage.exportWallet(sampleWallet(), file());
    String json = Files.readString(file());
    var tree = new com.fasterxml.jackson.databind.ObjectMapper().readTree(json);
    ((com.fasterxml.jackson.databind.node.ObjectNode) tree.get("wallet").get("transactions").get(0))
        .put("categoryId", java.util.UUID.randomUUID().toString());
    Files.writeString(file(), tree.toString());
    assertThrows(IOException.class, () -> storage.importWallet(file()));
  }

  @Test
  void importReplacementIsDurableAndIoFailureRollsBack() throws IOException {
    storage.exportWallet(sampleWallet(), file());
    var store = new FakeStore();
    try (var service = new FinanceService(store, new FakePasswordHasher(), CLOCK)) {
      service.register("alice", password());
      service.login("alice", password());
      service.addCategory(OperationType.EXPENSE, "Old category");
      var before = service.wallet();
      var replacement = storage.importWallet(file());
      store.saveFail = true;
      try {
        assertThrows(IOException.class, () -> service.replaceWallet(replacement));
        assertEquals(before, service.wallet());
        assertEquals(before, store.saved.get("alice").wallet());
      } finally {
        store.saveFail = false;
      }
      service.replaceWallet(replacement);
      assertEquals(replacement, service.wallet());
      assertEquals(replacement, store.saved.get("alice").wallet());
    }
  }

  @Test
  void missingSnapshotFailsWithoutCreatingIt() {
    assertThrows(IOException.class, () -> storage.importWallet(file()));
    assertFalse(Files.exists(file()));
  }
}
