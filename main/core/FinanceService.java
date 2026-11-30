package core;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

public final class FinanceService implements AutoCloseable {
  private final Store store;
  private final PasswordHasher hasher;
  private final Clock clock;
  private Map<String, Account> accounts;
  private String currentLogin;

  public FinanceService(Store store, PasswordHasher hasher, Clock clock) throws IOException {
    this.store = Objects.requireNonNull(store);
    this.hasher = Objects.requireNonNull(hasher);
    this.clock = Objects.requireNonNull(clock);
    accounts = new LinkedHashMap<>(store.load());
  }

  public String currentLogin() {
    return currentLogin;
  }

  public void register(String login, char[] password) throws IOException {
    try {
      if (currentLogin != null)
        throw new IllegalArgumentException("Сначала выйдите из текущей учётной записи.");
      Rules.login(login);
      if (accounts.containsKey(login)) throw new IllegalArgumentException("Этот логин уже занят.");
      if (password == null
          || password.length < 8
          || password.length > 128
          || java.nio.CharBuffer.wrap(password).chars().allMatch(Character::isWhitespace)) {
        throw new IllegalArgumentException(
            "Пароль должен содержать 8–128 символов и не быть пустым.");
      }
      Map<String, Account> next = new LinkedHashMap<>(accounts);
      next.put(login, new Account(hasher.hash(password), Wallet.empty()));
      commit(next);
    } finally {
      if (password != null) Arrays.fill(password, '\0');
    }
  }

  public void login(String login, char[] password) throws IOException {
    try {
      if (currentLogin != null) throw new IllegalArgumentException("Сначала выполните logout.");
      Rules.login(login);
      Map<String, Account> loaded = new LinkedHashMap<>(store.load());
      Account account = loaded.get(login);
      if (password == null
          || password.length > 128
          || account == null
          || !hasher.verify(password, account.passwordHash())) {
        throw new IllegalArgumentException("Неверный логин или пароль.");
      }
      accounts = loaded;
      currentLogin = login;
    } finally {
      if (password != null) Arrays.fill(password, '\0');
    }
  }

  public Wallet wallet() {
    requireLogin();
    return accounts.get(currentLogin).wallet();
  }

  public void logout() throws IOException {
    requireLogin();
    store.save(Map.copyOf(accounts));
    currentLogin = null;
  }

  @Override
  public void close() throws IOException {
    if (currentLogin != null) store.save(Map.copyOf(accounts));
  }

  private void requireLogin() {
    if (currentLogin == null)
      throw new IllegalArgumentException("Сначала авторизуйтесь: login <логин>.");
  }

  private void commit(Map<String, Account> next) throws IOException {
    store.save(Map.copyOf(next));
    accounts = next;
  }

  private void updateWallet(Wallet wallet) throws IOException {
    requireLogin();
    Map<String, Account> next = new LinkedHashMap<>(accounts);
    next.put(currentLogin, new Account(accounts.get(currentLogin).passwordHash(), wallet));
    commit(next);
  }

  private static Category findCategory(Wallet wallet, OperationType type, String name) {
    String normalized = Rules.text(name, "Категория", 80);
    for (Category category : wallet.categories()) {
      if (category.type() == type && category.name().equalsIgnoreCase(normalized)) {
        return category;
      }
    }
    throw new IllegalArgumentException("Категория не найдена: " + normalized + " (" + type + ").");
  }

  public void transfer(String recipient, BigDecimal amount, LocalDate date, String note)
      throws IOException {
    Wallet senderWallet = wallet();
    Rules.login(recipient);
    if (recipient.equals(currentLogin))
      throw new IllegalArgumentException("Нельзя переводить самому себе.");
    Account receiver = accounts.get(recipient);
    if (receiver == null) throw new IllegalArgumentException("Получатель не найден: " + recipient);
    amount = Rules.money(amount, false);
    if (balance().compareTo(amount) < 0)
      throw new IllegalArgumentException("Недостаточно средств для перевода.");
    UUID transferId = UUID.randomUUID();
    Wallet outgoing =
        withTransfer(
            senderWallet,
            OperationType.EXPENSE,
            "Переводы исходящие",
            amount,
            date,
            note,
            transferId,
            recipient);
    Wallet incoming =
        withTransfer(
            receiver.wallet(),
            OperationType.INCOME,
            "Переводы входящие",
            amount,
            date,
            note,
            transferId,
            currentLogin);
    Map<String, Account> next = new LinkedHashMap<>(accounts);
    next.put(currentLogin, new Account(accounts.get(currentLogin).passwordHash(), outgoing));
    next.put(recipient, new Account(receiver.passwordHash(), incoming));
    commit(next);
  }

  private static Wallet withTransfer(
      Wallet wallet,
      OperationType type,
      String categoryName,
      BigDecimal amount,
      LocalDate date,
      String note,
      UUID transferId,
      String counterparty) {
    List<Category> categories = new ArrayList<>(wallet.categories());
    Category category = null;
    for (Category existing : categories) {
      if (existing.type() == type && existing.name().equalsIgnoreCase(categoryName)) {
        category = existing;
        break;
      }
    }
    if (category == null) {
      category = new Category(UUID.randomUUID(), categoryName, type);
      categories.add(category);
    }
    List<Transaction> transactions = new ArrayList<>(wallet.transactions());
    transactions.add(
        new Transaction(
            UUID.randomUUID(), type, category.id(), amount, date, note, transferId, counterparty));
    return new Wallet(categories, transactions, wallet.budgets());
  }

  public LocalDate today() {
    return LocalDate.now(clock);
  }

  public Statistics stats(
      OperationType type, Set<String> categories, LocalDate from, LocalDate to) {
    Wallet wallet = wallet();
    Objects.requireNonNull(type, "Тип операции обязателен.");
    Objects.requireNonNull(categories, "Список категорий обязателен.");
    if (from != null) Rules.date(from);
    if (to != null) Rules.date(to);
    if (from != null && to != null && from.isAfter(to)) {
      throw new IllegalArgumentException("Начальная дата позже конечной.");
    }
    Set<UUID> ids = new LinkedHashSet<>();
    if (categories.isEmpty()) {
      for (Category category : wallet.categories()) {
        if (category.type() == type) ids.add(category.id());
      }
    } else {
      for (String category : categories) ids.add(findCategory(wallet, type, category).id());
    }
    Map<String, BigDecimal> totals = new LinkedHashMap<>();
    Map<UUID, String> names = new LinkedHashMap<>();
    for (Category category : wallet.categories()) {
      if (ids.contains(category.id())) {
        names.put(category.id(), category.name());
        totals.put(category.name(), new BigDecimal("0.00"));
      }
    }
    BigDecimal total = new BigDecimal("0.00");
    int count = 0;
    for (Transaction transaction : wallet.transactions()) {
      if (transaction.type() == type
          && ids.contains(transaction.categoryId())
          && (from == null || !transaction.date().isBefore(from))
          && (to == null || !transaction.date().isAfter(to))) {
        totals.merge(names.get(transaction.categoryId()), transaction.amount(), BigDecimal::add);
        total = total.add(transaction.amount());
        count++;
      }
    }
    return new Statistics(total, totals, count);
  }

  public BigDecimal balance() {
    return stats(OperationType.INCOME, Set.of(), null, null)
        .total()
        .subtract(stats(OperationType.EXPENSE, Set.of(), null, null).total());
  }

  public List<String> alerts(YearMonth month) {
    Rules.month(month);
    Wallet wallet = wallet();
    List<String> messages = new ArrayList<>();
    BigDecimal balance = balance();
    if (balance.signum() < 0)
      messages.add("Расходы превысили доходы. Баланс: " + balance + " руб.");
    if (balance.signum() == 0) messages.add("Баланс кошелька равен нулю.");
    Map<UUID, Category> categories = new LinkedHashMap<>();
    for (Category category : wallet.categories()) categories.put(category.id(), category);
    for (Budget budget : wallet.budgets()) {
      if (!budget.month().equals(month)) continue;
      Category category = categories.get(budget.categoryId());
      BigDecimal spent =
          stats(
                  OperationType.EXPENSE,
                  Set.of(category.name()),
                  month.atDay(1),
                  month.atEndOfMonth())
              .total();
      BigDecimal remaining = budget.limit().subtract(spent);
      String prefix = category.name() + " [" + month + "]: ";
      if (remaining.signum() < 0)
        messages.add(prefix + "превышен бюджет на " + remaining.abs() + " руб.");
      else if (remaining.signum() == 0) messages.add(prefix + "лимит бюджета исчерпан.");
      else if (spent.compareTo(budget.limit().multiply(new BigDecimal("0.8"))) >= 0) {
        messages.add(
            prefix + "израсходовано не менее 80% бюджета, осталось " + remaining + " руб.");
      }
    }
    return List.copyOf(messages);
  }

  public void replaceWallet(Wallet replacement) throws IOException {
    Wallet old = wallet();
    for (Transaction transaction : old.transactions()) {
      if (transaction.transferId() != null) throw transferImportError();
    }
    for (Transaction transaction : replacement.transactions()) {
      if (transaction.transferId() != null) throw transferImportError();
    }
    updateWallet(replacement);
  }

  private static IllegalArgumentException transferImportError() {
    return new IllegalArgumentException(
        "Импорт кошельков с переводами запрещён. Используйте резервную копию всего хранилища.");
  }

  public void addCategory(OperationType type, String name) throws IOException {
    Wallet old = wallet();
    List<Category> categories = new ArrayList<>(old.categories());
    categories.add(new Category(UUID.randomUUID(), name, type));
    updateWallet(new Wallet(categories, old.transactions(), old.budgets()));
  }

  public void renameCategory(OperationType type, String oldName, String newName)
      throws IOException {
    Wallet old = wallet();
    Category target = findCategory(old, type, oldName);
    List<Category> categories = new ArrayList<>(old.categories());
    for (int i = 0; i < categories.size(); i++) {
      if (categories.get(i).id().equals(target.id())) {
        categories.set(i, new Category(target.id(), newName, type));
        break;
      }
    }
    updateWallet(new Wallet(categories, old.transactions(), old.budgets()));
  }

  public void deleteCategory(OperationType type, String name) throws IOException {
    Wallet old = wallet();
    Category target = findCategory(old, type, name);
    for (Transaction transaction : old.transactions()) {
      if (transaction.categoryId().equals(target.id())) {
        throw new IllegalArgumentException(
            "Категория используется в операциях. Можно переименовать её.");
      }
    }
    for (Budget budget : old.budgets()) {
      if (budget.categoryId().equals(target.id())) {
        throw new IllegalArgumentException(
            "Категория используется в бюджетах. Можно переименовать её.");
      }
    }
    List<Category> categories = new ArrayList<>(old.categories());
    categories.remove(target);
    updateWallet(new Wallet(categories, old.transactions(), old.budgets()));
  }

  public void setBudget(String category, YearMonth month, BigDecimal limit) throws IOException {
    Wallet old = wallet();
    Category target = findCategory(old, OperationType.EXPENSE, category);
    Budget budget = new Budget(target.id(), month, limit);
    List<Budget> budgets = new ArrayList<>(old.budgets());
    budgets.removeIf(b -> b.categoryId().equals(target.id()) && b.month().equals(month));
    budgets.add(budget);
    updateWallet(new Wallet(old.categories(), old.transactions(), budgets));
  }

  public void removeBudget(String category, YearMonth month) throws IOException {
    Wallet old = wallet();
    Category target = findCategory(old, OperationType.EXPENSE, category);
    Rules.month(month);
    List<Budget> budgets = new ArrayList<>(old.budgets());
    budgets.removeIf(b -> b.categoryId().equals(target.id()) && b.month().equals(month));
    if (budgets.size() == old.budgets().size())
      throw new IllegalArgumentException("Бюджет на этот месяц не установлен.");
    updateWallet(new Wallet(old.categories(), old.transactions(), budgets));
  }

  public void addTransaction(
      OperationType type, String category, BigDecimal amount, LocalDate date, String note)
      throws IOException {
    Wallet old = wallet();
    Category target = findCategory(old, type, category);
    List<Transaction> transactions = new ArrayList<>(old.transactions());
    transactions.add(
        new Transaction(UUID.randomUUID(), type, target.id(), amount, date, note, null, null));
    updateWallet(new Wallet(old.categories(), transactions, old.budgets()));
  }
}
