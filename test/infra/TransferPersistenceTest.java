package infra;

import static org.junit.jupiter.api.Assertions.*;
import static support.TestSupport.*;

import com.fasterxml.jackson.databind.node.ObjectNode;
import core.*;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import support.TestSupport.FakePasswordHasher;

class TransferPersistenceTest {
  @TempDir Path directory;

  private Path file() {
    return directory.resolve("accounts.json");
  }

  private FinanceService fundedService() throws IOException {
    var service = new FinanceService(new JsonFileStorage(file()), new FakePasswordHasher(), CLOCK);
    service.register("alice", password());
    service.register("bob", password());
    service.login("alice", password());
    service.addCategory(OperationType.INCOME, "Salary");
    service.addTransaction(OperationType.INCOME, "Salary", money("100"), DATE, "");
    return service;
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "missing-pair",
        "amount",
        "date",
        "note",
        "counterparty",
        "direction",
        "unknown-enum",
        "duplicate-transaction"
      })
  void refusesCorruptedPairedTransfersWithoutResettingFile(String corruption) throws IOException {
    try (var service = fundedService()) {
      service.transfer("bob", money("10"), DATE, "gift");
    }
    var document = new com.fasterxml.jackson.databind.ObjectMapper().readTree(file().toFile());
    var bob = (ObjectNode) document.get("accounts").get("bob").get("wallet");
    var transactions = (com.fasterxml.jackson.databind.node.ArrayNode) bob.get("transactions");
    var incoming = (ObjectNode) transactions.get(0);
    switch (corruption) {
      case "missing-pair" -> transactions.removeAll();
      case "amount" -> incoming.put("amount", 11);
      case "date" -> incoming.put("date", "2025-03-01");
      case "note" -> incoming.put("note", "changed");
      case "counterparty" -> incoming.put("counterparty", "charlie");
      case "direction" -> {
        incoming.put("type", "EXPENSE");
        ((ObjectNode) bob.get("categories").get(0)).put("type", "EXPENSE");
      }
      case "unknown-enum" -> incoming.put("type", "UNKNOWN");
      case "duplicate-transaction" -> transactions.add(incoming.deepCopy());
      default -> fail("Unknown corruption");
    }
    Files.writeString(file(), document.toString());
    byte[] corrupted = Files.readAllBytes(file());
    assertThrows(IOException.class, () -> new JsonFileStorage(file()).load());
    assertArrayEquals(corrupted, Files.readAllBytes(file()));
  }

  @Test
  void realFilesystemTransferFailureRollsBackMemoryAndDurableReceiver() throws IOException {
    try (var service = fundedService()) {
      var before = service.wallet();
      var saved = new JsonFileStorage(file()).load();
      Path backup = directory.resolve("original.json");
      Files.move(file(), backup);
      Files.createDirectory(file());
      Files.writeString(file().resolve("block-atomic-move"), "keep");
      try {
        assertThrows(IOException.class, () -> service.transfer("bob", money("10"), DATE, ""));
        assertEquals(before, service.wallet());
        assertEquals(saved, new JsonFileStorage(backup).load());
        assertEquals("keep", Files.readString(file().resolve("block-atomic-move")));
        try (var paths = Files.list(directory)) {
          assertFalse(paths.anyMatch(p -> p.getFileName().toString().startsWith(".finance-")));
        }
      } finally {
        Files.delete(file().resolve("block-atomic-move"));
        Files.delete(file());
        Files.move(backup, file());
      }
      service.logout();
      service.login("bob", password());
      assertEquals(Wallet.empty(), service.wallet());
    }
  }
}
