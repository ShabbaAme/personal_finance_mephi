package core;

import static org.junit.jupiter.api.Assertions.*;
import static support.TestSupport.*;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class WalletTest {
  private final Category expense = category("Еда", OperationType.EXPENSE);
  private final Category income = category("Зарплата", OperationType.INCOME);

  @Test
  void makesDefensiveCopiesAndExposesImmutableLists() {
    var categories = new ArrayList<>(List.of(expense));
    var transactions = new ArrayList<>(List.of(transaction(expense, "1")));
    var budgets = new ArrayList<>(List.of(new Budget(expense.id(), MONTH, money("10"))));
    var wallet = new Wallet(categories, transactions, budgets);
    categories.clear();
    transactions.clear();
    budgets.clear();
    assertEquals(1, wallet.categories().size());
    assertEquals(1, wallet.transactions().size());
    assertEquals(1, wallet.budgets().size());
    assertThrows(UnsupportedOperationException.class, () -> wallet.categories().clear());
    assertThrows(UnsupportedOperationException.class, () -> wallet.transactions().clear());
    assertThrows(UnsupportedOperationException.class, () -> wallet.budgets().clear());
  }

  @Test
  void rejectsDuplicateCategoryIds() {
    var duplicate = new Category(expense.id(), "Другая", OperationType.INCOME);
    assertThrows(
        IllegalArgumentException.class,
        () -> new Wallet(List.of(expense, duplicate), List.of(), List.of()));
  }

  @Test
  void rejectsCaseInsensitiveDuplicateNamesWithinType() {
    var duplicate = category("еДА", OperationType.EXPENSE);
    assertThrows(
        IllegalArgumentException.class,
        () -> new Wallet(List.of(expense, duplicate), List.of(), List.of()));
  }

  @Test
  void allowsSameCategoryNameForDifferentTypes() {
    assertDoesNotThrow(
        () ->
            new Wallet(
                List.of(expense, category("Еда", OperationType.INCOME)), List.of(), List.of()));
  }

  @Test
  void rejectsUnknownTransactionCategory() {
    assertThrows(
        IllegalArgumentException.class,
        () -> new Wallet(List.of(income), List.of(transaction(expense, "1")), List.of()));
  }

  @Test
  void rejectsTransactionCategoryTypeMismatch() {
    var bad =
        new Transaction(
            UUID.randomUUID(),
            OperationType.INCOME,
            expense.id(),
            money("1"),
            DATE,
            "",
            null,
            null);
    assertThrows(
        IllegalArgumentException.class,
        () -> new Wallet(List.of(expense), List.of(bad), List.of()));
  }

  @Test
  void rejectsDuplicateTransactionIds() {
    var transaction = transaction(expense, "1");
    assertThrows(
        IllegalArgumentException.class,
        () -> new Wallet(List.of(expense), List.of(transaction, transaction), List.of()));
  }

  @Test
  void rejectsDuplicateTransferIdsWithinWallet() {
    var transferId = UUID.randomUUID();
    var one =
        new Transaction(
            UUID.randomUUID(),
            OperationType.EXPENSE,
            expense.id(),
            money("1"),
            DATE,
            "",
            transferId,
            "bob");
    var two =
        new Transaction(
            UUID.randomUUID(),
            OperationType.EXPENSE,
            expense.id(),
            money("2"),
            DATE,
            "",
            transferId,
            "bob");
    assertThrows(
        IllegalArgumentException.class,
        () -> new Wallet(List.of(expense), List.of(one, two), List.of()));
  }

  @Test
  void rejectsUnknownOrIncomeBudgetCategories() {
    var budget = new Budget(expense.id(), MONTH, money("10"));
    assertThrows(
        IllegalArgumentException.class, () -> new Wallet(List.of(), List.of(), List.of(budget)));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new Wallet(
                List.of(income), List.of(), List.of(new Budget(income.id(), MONTH, money("10")))));
  }

  @Test
  void rejectsDuplicateBudgetMonthButAllowsOtherMonths() {
    var budget = new Budget(expense.id(), MONTH, money("10"));
    assertThrows(
        IllegalArgumentException.class,
        () -> new Wallet(List.of(expense), List.of(), List.of(budget, budget)));
    assertDoesNotThrow(
        () ->
            new Wallet(
                List.of(expense),
                List.of(),
                List.of(budget, new Budget(expense.id(), MONTH.plusMonths(1), money("20")))));
  }

  @Test
  void transferMetadataMustBeComplete() {
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new Transaction(
                UUID.randomUUID(),
                OperationType.EXPENSE,
                expense.id(),
                money("1"),
                DATE,
                "",
                UUID.randomUUID(),
                null));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new Transaction(
                UUID.randomUUID(),
                OperationType.EXPENSE,
                expense.id(),
                money("1"),
                DATE,
                "",
                null,
                "bob"));
  }

  @Test
  void normalizesNotesAndRejectsControlCharacters() {
    assertEquals(
        "",
        new Transaction(
                UUID.randomUUID(),
                OperationType.EXPENSE,
                expense.id(),
                money("1"),
                DATE,
                null,
                null,
                null)
            .note());
    assertEquals(
        "note",
        new Transaction(
                UUID.randomUUID(),
                OperationType.EXPENSE,
                expense.id(),
                money("1"),
                DATE,
                " note ",
                null,
                null)
            .note());
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new Transaction(
                UUID.randomUUID(),
                OperationType.EXPENSE,
                expense.id(),
                money("1"),
                DATE,
                "bad\n",
                null,
                null));
  }
}
