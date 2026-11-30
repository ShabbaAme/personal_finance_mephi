package core;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

public record Wallet(
    List<Category> categories, List<Transaction> transactions, List<Budget> budgets) {
  public Wallet {
    categories = List.copyOf(categories);
    transactions = List.copyOf(transactions);
    budgets = List.copyOf(budgets);
    check(categories, transactions, budgets);
  }

  public static Wallet empty() {
    return new Wallet(List.of(), List.of(), List.of());
  }

  private static void check(
      List<Category> categories, List<Transaction> transactions, List<Budget> budgets) {
    Set<UUID> ids = new HashSet<>();
    Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    for (Category category : categories) {
      if (!ids.add(category.id()) || !names.add(category.type() + ":" + category.name())) {
        throw new IllegalArgumentException("Повторяющаяся категория.");
      }
    }
    Map<UUID, Category> byId = new HashMap<>();
    for (Category category : categories) byId.put(category.id(), category);
    ids.clear();
    Set<UUID> transfers = new HashSet<>();
    for (Transaction transaction : transactions) {
      Category category = byId.get(transaction.categoryId());
      if (!ids.add(transaction.id()) || category == null || category.type() != transaction.type()) {
        throw new IllegalArgumentException("Некорректная операция или ссылка на категорию.");
      }
      if (transaction.transferId() != null && !transfers.add(transaction.transferId())) {
        throw new IllegalArgumentException("Повторяющийся перевод.");
      }
    }
    Set<String> keys = new HashSet<>();
    for (Budget budget : budgets) {
      Category category = byId.get(budget.categoryId());
      if (category == null
          || category.type() != OperationType.EXPENSE
          || !keys.add(budget.categoryId() + ":" + budget.month())) {
        throw new IllegalArgumentException("Некорректный бюджет или повтор месяца/категории.");
      }
    }
  }
}
