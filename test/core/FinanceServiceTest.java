package core;

import static org.junit.jupiter.api.Assertions.*;
import static support.TestSupport.*;

import java.io.IOException;
import java.time.LocalDate;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import support.TestSupport.FakePasswordHasher;
import support.TestSupport.FakeStore;

class FinanceServiceTest {
  FakeStore store;
  FinanceService service;

  @BeforeEach
  void setUp() throws IOException {
    store = new FakeStore();
    service = new FinanceService(store, new FakePasswordHasher(), CLOCK);
    service.register("alice", password());
    service.login("alice", password());
    service.addCategory(OperationType.INCOME, "Зарплата");
    service.addCategory(OperationType.EXPENSE, "Еда");
    service.addCategory(OperationType.EXPENSE, "Транспорт");
  }

  @AfterEach
  void close() throws IOException {
    store.saveFail = false;
    service.close();
  }

  private void expense(String category, String amount, LocalDate date) throws IOException {
    service.addTransaction(OperationType.EXPENSE, category, money(amount), date, "");
  }

  @Test
  void example63000Income8300ExpensesAndBudgets() throws IOException {
    service.addTransaction(OperationType.INCOME, "Зарплата", money("63000"), DATE, "");
    expense("Еда", "5800", DATE);
    expense("Транспорт", "2500", DATE);
    service.setBudget("Еда", MONTH, money("7000"));
    service.setBudget("Транспорт", MONTH, money("3000"));
    assertEquals(money("63000"), service.stats(OperationType.INCOME, Set.of(), null, null).total());
    var stats = service.stats(OperationType.EXPENSE, Set.of(), null, null);
    assertEquals(money("8300"), stats.total());
    assertEquals(Map.of("Еда", money("5800"), "Транспорт", money("2500")), stats.byCategory());
    assertEquals(2, stats.count());
    assertEquals(money("54700"), service.balance());
    assertEquals(2, service.alerts(MONTH).stream().filter(s -> s.contains("80%")).count());
  }

  @Test
  void filtersCategoriesCaseInsensitivelyAndDatesInclusively() throws IOException {
    expense("Еда", "1", DATE.minusDays(1));
    expense("Еда", "2", DATE);
    expense("Еда", "4", DATE.plusDays(1));
    expense("Транспорт", "8", DATE);
    var stats = service.stats(OperationType.EXPENSE, Set.of("еДА"), DATE, DATE);
    assertEquals(money("2"), stats.total());
    assertEquals(1, stats.count());
    assertEquals(Map.of("Еда", money("2")), stats.byCategory());
    assertThrows(UnsupportedOperationException.class, () -> stats.byCategory().clear());
  }

  @Test
  void emptyStatisticsRetainZeroCategoryTotals() {
    var stats = service.stats(OperationType.EXPENSE, Set.of(), null, null);
    assertEquals(money("0"), stats.total());
    assertEquals(0, stats.count());
    assertEquals(Map.of("Еда", money("0"), "Транспорт", money("0")), stats.byCategory());
  }

  @Test
  void rejectsUnknownCategoryAndReversedDateFilter() {
    var before = service.wallet();
    assertThrows(IllegalArgumentException.class, () -> expense("Unknown", "1", DATE));
    assertThrows(
        IllegalArgumentException.class,
        () -> service.stats(OperationType.EXPENSE, Set.of("Unknown"), null, null));
    assertThrows(
        IllegalArgumentException.class,
        () -> service.stats(OperationType.EXPENSE, Set.of(), DATE.plusDays(1), DATE));
    assertThrows(
        IllegalArgumentException.class, () -> service.setBudget("Зарплата", MONTH, money("1")));
    assertEquals(before, service.wallet());
  }

  @ParameterizedTest
  @CsvSource({"79.99,none", "80,80%", "100,исчерпан", "100.01,превышен"})
  void budgetThresholdsAreExact(String spent, String expected) throws IOException {
    service.setBudget("Еда", MONTH, money("100"));
    expense("Еда", spent, DATE);
    var categoryAlerts = service.alerts(MONTH).stream().filter(s -> s.startsWith("Еда [")).toList();
    if (expected.equals("none")) assertTrue(categoryAlerts.isEmpty());
    else {
      assertEquals(1, categoryAlerts.size());
      assertTrue(categoryAlerts.getFirst().contains(expected));
    }
  }

  @Test
  void monthBoundaryExcludesAdjacentMonthAndHonorsLeapDay() throws IOException {
    var february = java.time.YearMonth.of(2024, 2);
    service.setBudget("Еда", february, money("100"));
    expense("Еда", "40", february.atDay(1));
    expense("Еда", "40", february.atEndOfMonth());
    expense("Еда", "1000", february.atDay(1).minusDays(1));
    expense("Еда", "1000", february.plusMonths(1).atDay(1));
    assertTrue(
        service.alerts(february).stream().anyMatch(s -> s.contains("80%") && s.contains("20.00")));
    assertFalse(
        service.alerts(february.plusMonths(1)).stream().anyMatch(s -> s.startsWith("Еда [")));
  }

  @Test
  void zeroBudgetAndBalanceWarningsAreReported() throws IOException {
    assertTrue(service.alerts(MONTH).stream().anyMatch(s -> s.contains("равен нулю")));
    service.setBudget("Еда", MONTH, money("0"));
    assertTrue(service.alerts(MONTH).stream().anyMatch(s -> s.contains("исчерпан")));
    expense("Еда", "1", DATE);
    assertTrue(
        service.alerts(MONTH).stream().anyMatch(s -> s.contains("Расходы превысили доходы")));
    assertTrue(service.alerts(MONTH).stream().anyMatch(s -> s.contains("превышен бюджет на 1.00")));
  }

  @Test
  void renamePreservesTransactionAndBudgetReferences() throws IOException {
    expense("Еда", "10", DATE);
    service.setBudget("Еда", MONTH, money("100"));
    var before = service.wallet();
    var id =
        before.categories().stream()
            .filter(c -> c.name().equals("Еда"))
            .findFirst()
            .orElseThrow()
            .id();
    service.renameCategory(OperationType.EXPENSE, "еда", "Продукты");
    assertEquals(before.transactions(), service.wallet().transactions());
    assertEquals(before.budgets(), service.wallet().budgets());
    assertEquals(
        id,
        service.wallet().categories().stream()
            .filter(c -> c.name().equals("Продукты"))
            .findFirst()
            .orElseThrow()
            .id());
    assertEquals(
        money("10"), service.stats(OperationType.EXPENSE, Set.of("Продукты"), null, null).total());
    assertThrows(
        IllegalArgumentException.class,
        () -> service.stats(OperationType.EXPENSE, Set.of("Еда"), null, null));
  }

  @Test
  void rejectsDeletionReferencedByTransactionOrBudgetAndAllowsUnused() throws IOException {
    expense("Еда", "1", DATE);
    service.setBudget("Транспорт", MONTH, money("10"));
    assertThrows(
        IllegalArgumentException.class, () -> service.deleteCategory(OperationType.EXPENSE, "Еда"));
    assertThrows(
        IllegalArgumentException.class,
        () -> service.deleteCategory(OperationType.EXPENSE, "Транспорт"));
    service.deleteCategory(OperationType.INCOME, "Зарплата");
    assertEquals(2, service.wallet().categories().size());
  }

  @Test
  void duplicateNamesAndRenameCollisionLeaveWalletUnchanged() {
    var before = service.wallet();
    assertThrows(
        IllegalArgumentException.class, () -> service.addCategory(OperationType.EXPENSE, "еДа"));
    assertThrows(
        IllegalArgumentException.class,
        () -> service.renameCategory(OperationType.EXPENSE, "Еда", "Транспорт"));
    assertEquals(before, service.wallet());
  }

  @Test
  void budgetUpdateReplacesOnlySameMonthAndRemovalValidatesExistence() throws IOException {
    service.setBudget("Еда", MONTH, money("10"));
    service.setBudget("Еда", MONTH.plusMonths(1), money("20"));
    service.setBudget("Еда", MONTH, money("30"));
    assertEquals(2, service.wallet().budgets().size());
    assertEquals(
        money("30"),
        service.wallet().budgets().stream()
            .filter(b -> b.month().equals(MONTH))
            .findFirst()
            .orElseThrow()
            .limit());
    service.removeBudget("Еда", MONTH);
    assertEquals(1, service.wallet().budgets().size());
    assertThrows(IllegalArgumentException.class, () -> service.removeBudget("Еда", MONTH));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "category",
        "rename",
        "delete",
        "transaction",
        "budget",
        "remove-budget",
        "replacement"
      })
  void failedCommitNeverPublishesWalletChanges(String operation) throws IOException {
    service.setBudget("Еда", MONTH, money("100"));
    var before = service.wallet();
    var persisted = Map.copyOf(store.saved);
    store.saveFail = true;
    assertThrows(
        IOException.class,
        () -> {
          switch (operation) {
            case "category" -> service.addCategory(OperationType.EXPENSE, "Новая");
            case "rename" -> service.renameCategory(OperationType.EXPENSE, "Еда", "Продукты");
            case "delete" -> service.deleteCategory(OperationType.EXPENSE, "Транспорт");
            case "transaction" -> expense("Еда", "1", DATE);
            case "budget" -> service.setBudget("Еда", MONTH, money("200"));
            case "remove-budget" -> service.removeBudget("Еда", MONTH);
            case "replacement" -> service.replaceWallet(sampleWallet());
            default -> fail("Unknown test operation");
          }
        });
    assertEquals(before, service.wallet());
    assertEquals(persisted, store.saved);
  }

  @Test
  void replacementCompletelyReplacesRatherThanMergesWallet() throws IOException {
    expense("Еда", "1", DATE);
    var replacement = sampleWallet();
    service.replaceWallet(replacement);
    assertEquals(replacement, service.wallet());
    assertEquals(replacement, store.saved.get("alice").wallet());
  }
}
