package core;

import static org.junit.jupiter.api.Assertions.*;
import static support.TestSupport.*;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import support.TestSupport.FakePasswordHasher;
import support.TestSupport.FakeStore;

class FinanceTransferTest {
  FakeStore store;
  FinanceService service;

  @BeforeEach
  void setUp() throws IOException {
    store = new FakeStore();
    service = new FinanceService(store, new FakePasswordHasher(), CLOCK);
    service.register("alice", password());
    service.register("bob", password());
    service.login("alice", password());
    service.addCategory(OperationType.INCOME, "Salary");
    service.addTransaction(OperationType.INCOME, "Salary", money("100"), DATE, "");
  }

  @AfterEach
  void close() throws IOException {
    store.saveFail = false;
    service.close();
  }

  @Test
  void transferCreatesMatchingIdsAndPersistsReceiverInSingleCommit() throws IOException {
    int saves = store.saves;
    service.transfer("bob", money("30"), DATE, "gift");
    assertEquals(saves + 1, store.saves);
    assertEquals(money("70"), service.balance());
    var outgoing = service.wallet().transactions().getLast();
    var incoming = store.saved.get("bob").wallet().transactions().getFirst();
    assertNotNull(outgoing.transferId());
    assertEquals(outgoing.transferId(), incoming.transferId());
    assertNotEquals(outgoing.id(), incoming.id());
    assertEquals(OperationType.EXPENSE, outgoing.type());
    assertEquals(OperationType.INCOME, incoming.type());
    assertEquals("bob", outgoing.counterparty());
    assertEquals("alice", incoming.counterparty());
    assertEquals(outgoing.amount(), incoming.amount());
    assertEquals(outgoing.date(), incoming.date());
    assertEquals("gift", incoming.note());
    service.logout();
    service.login("bob", password());
    assertEquals(money("30"), service.balance());
  }

  @Test
  void repeatedTransfersReuseCategoriesButHaveUniqueTransferIds() throws IOException {
    service.transfer("bob", money("10"), DATE, "");
    service.transfer("bob", money("20"), DATE, "");
    var transactions = service.wallet().transactions();
    assertNotEquals(transactions.get(1).transferId(), transactions.get(2).transferId());
    assertEquals(transactions.get(1).categoryId(), transactions.get(2).categoryId());
    assertEquals(1, store.saved.get("bob").wallet().categories().size());
  }

  @ParameterizedTest
  @CsvSource({"alice,1", "missing,1", "bob,100.01", "bob,0", "bob,-1"})
  void rejectsSelfMissingInsufficientAndInvalidTransfers(String recipient, String amount) {
    var before = service.wallet();
    var persisted = Map.copyOf(store.saved);
    assertThrows(
        IllegalArgumentException.class, () -> service.transfer(recipient, money(amount), DATE, ""));
    assertEquals(before, service.wallet());
    assertEquals(persisted, store.saved);
  }

  @Test
  void transferCanSpendExactRemainingBalance() throws IOException {
    service.transfer("bob", money("100"), DATE, "");
    assertEquals(money("0"), service.balance());
    assertEquals(money("100"), store.saved.get("bob").wallet().transactions().getFirst().amount());
  }

  @Test
  void ioFailureRollsBackBothSidesIncludingAutoCreatedCategories() throws IOException {
    var before = service.wallet();
    var persisted = Map.copyOf(store.saved);
    store.saveFail = true;
    assertThrows(IOException.class, () -> service.transfer("bob", money("30"), DATE, ""));
    assertEquals(before, service.wallet());
    assertEquals(persisted, store.saved);
    store.saveFail = false;
    service.logout();
    service.login("bob", password());
    assertEquals(Wallet.empty(), service.wallet());
  }

  @Test
  void invalidTransferDateDoesNotCreateReceiverOrSenderEntries() {
    var persisted = Map.copyOf(store.saved);
    assertThrows(
        IllegalArgumentException.class, () -> service.transfer("bob", money("1"), null, ""));
    assertEquals(persisted, store.saved);
    assertEquals(1, service.wallet().categories().size());
  }

  @Test
  void rejectsImportWhenExistingWalletContainsTransfers() throws IOException {
    service.transfer("bob", money("1"), DATE, "");
    var before = service.wallet();
    assertThrows(IllegalArgumentException.class, () -> service.replaceWallet(Wallet.empty()));
    assertEquals(before, service.wallet());
  }

  @Test
  void rejectsImportContainingTransferEvenIntoCleanWallet() {
    var category = category("Transfer", OperationType.INCOME);
    var transfer =
        new Transaction(
            java.util.UUID.randomUUID(),
            OperationType.INCOME,
            category.id(),
            money("1"),
            DATE,
            "",
            java.util.UUID.randomUUID(),
            "bob");
    var replacement = new Wallet(List.of(category), List.of(transfer), List.of());
    var before = service.wallet();
    assertThrows(IllegalArgumentException.class, () -> service.replaceWallet(replacement));
    assertEquals(before, service.wallet());
  }
}
