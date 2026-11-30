package cli;

import core.Budget;
import core.Category;
import core.FinanceService;
import core.OperationType;
import core.Statistics;
import core.Transaction;
import core.Wallet;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

public final class ReportRenderer {
  private ReportRenderer() {}

  public static String money(BigDecimal amount) {
    return amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
  }

  public static String text(String value) {
    if (value == null) return "";
    StringBuilder safe = new StringBuilder();
    value.codePoints().forEach(c -> safe.appendCodePoint(Character.isISOControl(c) ? ' ' : c));
    return safe.toString();
  }

  public static String type(OperationType type) {
    return type == OperationType.INCOME ? "Доход" : "Расход";
  }

  public static String categories(Wallet wallet) {
    StringBuilder result = new StringBuilder("Категории:\n");
    List<Category> categories = new ArrayList<>(wallet.categories());
    categories.sort(Comparator.comparing(Category::type).thenComparing(Category::name));
    for (Category category : categories) {
      result
          .append("  ")
          .append(type(category.type()))
          .append(": ")
          .append(text(category.name()))
          .append('\n');
    }
    if (wallet.categories().isEmpty())
      result.append("  Пока нет категорий. Используйте category add.\n");
    return result.toString();
  }

  public static String statistics(OperationType type, Statistics statistics) {
    StringBuilder result = new StringBuilder(type(type)).append(" — статистика\n");
    result.append("Операций: ").append(statistics.count()).append('\n');
    result.append("Итого: ").append(money(statistics.total())).append('\n');
    if (statistics.count() == 0) result.append("Нет операций за выбранный период.\n");
    for (var entry : new TreeMap<>(statistics.byCategory()).entrySet()) {
      result
          .append("  ")
          .append(text(entry.getKey()))
          .append(": ")
          .append(money(entry.getValue()))
          .append('\n');
    }
    return result.toString();
  }

  public static String report(FinanceService service, YearMonth month) {
    Wallet wallet = service.wallet();
    Statistics income =
        service.stats(OperationType.INCOME, Set.of(), month.atDay(1), month.atEndOfMonth());
    Statistics expense =
        service.stats(OperationType.EXPENSE, Set.of(), month.atDay(1), month.atEndOfMonth());
    StringBuilder result = new StringBuilder("Отчёт за ").append(month).append('\n');
    result.append("Пользователь: ").append(text(service.currentLogin())).append('\n');
    result.append("Баланс за всё время: ").append(money(service.balance())).append('\n');
    result
        .append("Доходы за всё время: ")
        .append(money(service.stats(OperationType.INCOME, Set.of(), null, null).total()))
        .append('\n');
    result
        .append("Расходы за всё время: ")
        .append(money(service.stats(OperationType.EXPENSE, Set.of(), null, null).total()))
        .append('\n');
    result.append("Доходы за месяц: ").append(money(income.total())).append('\n');
    result.append("Расходы за месяц: ").append(money(expense.total())).append('\n');
    result
        .append("Итог месяца: ")
        .append(money(income.total().subtract(expense.total())))
        .append("\n\n");
    result.append(statistics(OperationType.INCOME, income)).append('\n');
    result.append(statistics(OperationType.EXPENSE, expense)).append("\nБюджеты на месяц:\n");
    Map<UUID, String> names = names(wallet);
    Map<UUID, BigDecimal> spent = new HashMap<>();
    for (Transaction transaction : wallet.transactions()) {
      if (transaction.type() == OperationType.EXPENSE
          && YearMonth.from(transaction.date()).equals(month)) {
        spent.merge(transaction.categoryId(), transaction.amount(), BigDecimal::add);
      }
    }
    List<Budget> budgets = new ArrayList<>();
    for (Budget budget : wallet.budgets()) {
      if (budget.month().equals(month)) budgets.add(budget);
    }
    budgets.sort(Comparator.comparing(b -> names.get(b.categoryId())));
    if (budgets.isEmpty()) result.append("  Не заданы.\n");
    for (Budget budget : budgets) {
      BigDecimal used = spent.getOrDefault(budget.categoryId(), BigDecimal.ZERO);
      BigDecimal remaining = budget.limit().subtract(used);
      result
          .append("  ")
          .append(text(names.get(budget.categoryId())))
          .append(": лимит ")
          .append(money(budget.limit()))
          .append(", потрачено ")
          .append(money(used))
          .append(", остаток ")
          .append(money(remaining));
      if (remaining.signum() < 0)
        result.append(" (превышение ").append(money(remaining.abs())).append(')');
      result.append('\n');
    }
    for (String alert : service.alerts(month))
      result.append("Внимание: ").append(text(alert)).append('\n');
    return result.toString();
  }

  public static String history(Wallet wallet) {
    StringBuilder result = new StringBuilder("История операций (новые сначала):\n");
    Map<UUID, String> names = names(wallet);
    List<Transaction> transactions = new ArrayList<>(wallet.transactions().reversed());
    transactions.sort(Comparator.comparing(Transaction::date).reversed());
    for (Transaction transaction : transactions) {
      result
          .append(transaction.date())
          .append(" | ")
          .append(type(transaction.type()))
          .append(" | ")
          .append(text(names.get(transaction.categoryId())))
          .append(" | ")
          .append(money(transaction.amount()));
      if (transaction.transferId() != null) {
        result
            .append(" | перевод: ")
            .append(text(transaction.counterparty()))
            .append(" | ID перевода: ")
            .append(transaction.transferId());
      }
      if (!transaction.note().isEmpty()) result.append(" | ").append(text(transaction.note()));
      result.append('\n');
    }
    if (wallet.transactions().isEmpty()) result.append("  Пока нет операций.\n");
    return result.toString();
  }

  private static Map<UUID, String> names(Wallet wallet) {
    Map<UUID, String> names = new HashMap<>();
    for (Category category : wallet.categories()) names.put(category.id(), category.name());
    return names;
  }
}
