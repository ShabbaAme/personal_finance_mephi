package cli;

import core.FinanceService;
import core.OperationType;
import core.Rules;
import infra.JsonFileStorage;
import java.io.BufferedReader;
import java.io.Console;
import java.io.EOFException;
import java.io.IOException;
import java.io.PrintWriter;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Russian interactive command line. Owns and closes the service and supplied input. */
public final class ConsoleCli {
  private final FinanceService service;
  private final JsonFileStorage storage;
  private final BufferedReader input;
  private final PrintWriter output;
  private final Path canonicalStore;
  private boolean failed;

  public ConsoleCli(
      FinanceService service,
      JsonFileStorage storage,
      BufferedReader input,
      PrintWriter output,
      Path canonicalStore) {
    this.service = service;
    this.storage = storage;
    this.input = input;
    this.output = output;
    this.canonicalStore = canonicalStore.toAbsolutePath().normalize();
  }

  /** Returns a nonzero status for any I/O failure, including saving or closing. */
  public int run() {
    output.println("Личные финансы. Команда help — справка. Пароли вводятся только по запросу.");
    try {
      boolean running = true;
      while (running) {
        output.print(
            service.currentLogin() == null
                ? "finance> "
                : ReportRenderer.text(service.currentLogin()) + "> ");
        output.flush();
        String line = input.readLine();
        if (line == null) break;
        try {
          List<String> args = Tokenizer.tokenize(line);
          if (!args.isEmpty()) running = execute(args);
        } catch (EOFException e) {
          break;
        } catch (IllegalArgumentException | DateTimeException e) {
          error(e);
        } catch (IOException e) {
          failed = true;
          error(e);
        }
      }
    } catch (IOException e) {
      failed = true;
      error(e);
    } finally {
      try {
        service.close();
      } catch (IOException e) {
        failed = true;
        error(e);
      } finally {
        try {
          input.close();
        } catch (IOException e) {
          failed = true;
          error(e);
        }
        output.flush();
      }
    }
    if (output.checkError()) failed = true;
    return failed ? 1 : 0;
  }

  private boolean execute(List<String> a) throws IOException {
    switch (a.getFirst()) {
      case "help" -> {
        size(a, 1, 1, "help");
        output.print(HELP);
      }
      case "exit" -> {
        size(a, 1, 1, "exit");
        return false;
      }
      case "register", "login" -> authenticate(a);
      case "logout" -> {
        size(a, 1, 1, "logout");
        service.logout();
        output.println("Вы вышли из учётной записи.");
      }
      case "category" -> category(a);
      case "categories" -> {
        size(a, 1, 1, "categories");
        output.print(ReportRenderer.categories(service.wallet()));
      }
      case "income", "expense", "transfer" -> transaction(a);
      case "budget" -> budget(a);
      case "report" -> report(a);
      case "stats" -> statistics(a);
      case "history" -> {
        size(a, 1, 1, "history");
        output.print(ReportRenderer.history(service.wallet()));
      }
      case "balance" -> {
        size(a, 1, 1, "balance");
        output.println("Баланс: " + ReportRenderer.money(service.balance()));
      }
      case "export" -> exportWallet(a);
      case "import" -> importWallet(a);
      default -> throw new IllegalArgumentException("Неизвестная команда. Введите help.");
    }
    return true;
  }

  private void authenticate(List<String> a) throws IOException {
    size(a, 2, 2, a.getFirst() + " login (пароль будет запрошен отдельно)");
    char[] password = password();
    if (a.getFirst().equals("register")) {
      service.register(a.get(1), password);
      output.println("Регистрация завершена. Для входа используйте login.");
    } else {
      service.login(a.get(1), password);
      output.println("Вход выполнен: " + service.currentLogin());
      alerts(YearMonth.from(service.today()));
    }
  }

  private char[] password() throws IOException {
    Console console = System.console();
    if (console != null) {
      char[] password = console.readPassword("Пароль: ");
      if (password == null) throw new EOFException();
      return password;
    }
    output.print("Пароль (в этой консоли ввод может отображаться): ");
    output.flush();
    String line = input.readLine();
    if (line == null) throw new EOFException();
    return line.toCharArray();
  }

  private void category(List<String> a) throws IOException {
    size(
        a,
        4,
        5,
        "category add|delete income|expense \"name\" / category rename income|expense \"old\" \"new\"");
    OperationType type = operationType(a.get(2));
    switch (a.get(1)) {
      case "add" -> {
        size(a, 4, 4, "category add income|expense \"name\"");
        service.addCategory(type, a.get(3));
      }
      case "delete" -> {
        size(a, 4, 4, "category delete income|expense \"name\"");
        service.deleteCategory(type, a.get(3));
      }
      case "rename" -> {
        size(a, 5, 5, "category rename income|expense \"old\" \"new\"");
        service.renameCategory(type, a.get(3), a.get(4));
      }
      default -> throw new IllegalArgumentException("Допустимы category add, rename, delete.");
    }
    output.println("Категории сохранены.");
  }

  private void transaction(List<String> a) throws IOException {
    size(a, 3, 5, a.getFirst() + " category|recipient amount [YYYY-MM-DD|-] [\"note\"]");
    BigDecimal amount = Rules.parseMoney(a.get(2), false);
    LocalDate date = service.today();
    String note = "";
    if (a.size() >= 4) {
      String fourth = a.get(3);
      if (fourth.equals("-")) {
        if (a.size() == 5) note = a.get(4);
      } else if (a.size() == 5 || fourth.matches("[+-]?\\d{4,}-.*")) {
        date = LocalDate.parse(fourth);
        if (a.size() == 5) note = a.get(4);
      } else {
        note = fourth;
      }
    }
    if (a.getFirst().equals("transfer")) service.transfer(a.get(1), amount, date, note);
    else service.addTransaction(operationType(a.getFirst()), a.get(1), amount, date, note);
    output.println("Операция сохранена.");
    alerts(YearMonth.from(date));
  }

  private void budget(List<String> a) throws IOException {
    size(
        a, 3, 5, "budget set \"category\" amount [YYYY-MM] / budget remove \"category\" [YYYY-MM]");
    switch (a.get(1)) {
      case "set" -> {
        size(a, 4, 5, "budget set \"category\" amount [YYYY-MM]");
        YearMonth month =
            a.size() == 5 ? YearMonth.parse(a.get(4)) : YearMonth.from(service.today());
        service.setBudget(a.get(2), month, Rules.parseMoney(a.get(3), true));
        output.println("Бюджет сохранён.");
        alerts(month);
      }
      case "remove" -> {
        size(a, 3, 4, "budget remove \"category\" [YYYY-MM]");
        service.removeBudget(
            a.get(2), a.size() == 4 ? YearMonth.parse(a.get(3)) : YearMonth.from(service.today()));
        output.println("Бюджет удалён.");
      }
      default -> throw new IllegalArgumentException("Допустимы budget set и budget remove.");
    }
  }

  private void statistics(List<String> a) {
    size(
        a,
        2,
        Integer.MAX_VALUE,
        "stats income|expense [from to [\"category\" ...]]; граница '-' — без ограничения");
    OperationType type = operationType(a.get(1));
    LocalDate from = null;
    LocalDate to = null;
    Set<String> categories = new HashSet<>();
    if (a.size() > 2) {
      size(a, 4, Integer.MAX_VALUE, "stats income|expense from to [\"category\" ...]");
      from = a.get(2).equals("-") ? null : LocalDate.parse(a.get(2));
      to = a.get(3).equals("-") ? null : LocalDate.parse(a.get(3));
      categories.addAll(a.subList(4, a.size()));
    }
    output.print(ReportRenderer.statistics(type, service.stats(type, categories, from, to)));
  }

  private void report(List<String> a) throws IOException {
    size(a, 1, 3, "report [YYYY-MM|-] [\"path.txt\"]");
    YearMonth month =
        a.size() < 2 || a.get(1).equals("-")
            ? YearMonth.from(service.today())
            : YearMonth.parse(a.get(1));
    String rendered = ReportRenderer.report(service, month);
    if (a.size() == 3) {
      Path path = safePath(a.get(2), true);
      Files.writeString(
          path,
          rendered,
          StandardCharsets.UTF_8,
          StandardOpenOption.CREATE_NEW,
          StandardOpenOption.WRITE);
      output.println("Отчёт записан: " + ReportRenderer.text(path.toString()));
    } else output.print(rendered);
  }

  private void alerts(YearMonth month) {
    for (String alert : service.alerts(month))
      output.println("Внимание: " + ReportRenderer.text(alert));
  }

  private void exportWallet(List<String> a) throws IOException {
    size(a, 2, 2, "export \"path.json\"");
    var wallet = service.wallet();
    Path path = safePath(a.get(1), true);
    storage.exportWallet(wallet, path);
    output.println("Кошелёк экспортирован: " + ReportRenderer.text(path.toString()));
  }

  private void importWallet(List<String> a) throws IOException {
    size(a, 2, 2, "import \"path.json\"");
    service.wallet();
    Path path = safePath(a.get(1), false);
    var wallet = storage.importWallet(path);
    output.print("Импорт полностью заменит текущий кошелёк. Для подтверждения введите да: ");
    output.flush();
    if (!"да".equals(input.readLine())) {
      output.println("Импорт отменён.");
      return;
    }
    service.replaceWallet(wallet);
    output.println("Кошелёк импортирован и сохранён.");
    alerts(YearMonth.from(service.today()));
  }

  private Path safePath(String name, boolean destination) throws IOException {
    if (name.isBlank()) throw new IllegalArgumentException("Путь не должен быть пустым.");
    Path path = Path.of(name).toAbsolutePath().normalize();
    if (path.equals(canonicalStore)) {
      throw new IllegalArgumentException(
          "Нельзя использовать файл хранилища для импорта, экспорта или отчёта.");
    }
    if (destination && Files.exists(path)) {
      throw new IllegalArgumentException("Файл уже существует. Выберите новое имя: " + path);
    }
    if (!destination && !Files.isRegularFile(path)) {
      throw new IllegalArgumentException("Файл импорта не найден.");
    }
    return path;
  }

  private static void size(List<String> args, int min, int max, String syntax) {
    if (args.size() < min || args.size() > max)
      throw new IllegalArgumentException("Синтаксис: " + syntax);
  }

  private static OperationType operationType(String value) {
    return switch (value) {
      case "income" -> OperationType.INCOME;
      case "expense" -> OperationType.EXPENSE;
      default ->
          throw new IllegalArgumentException("Тип операции: income (доход) или expense (расход).");
    };
  }

  private static final String HELP =
      """
      Команды (английские имена, регистр важен):
        register login                      Регистрация; затем нужен отдельный вход
        login login                         Вход в существующую учётную запись
        logout                              Выход с сохранением
        category add income|expense "name"  Создать категорию дохода/расхода
        category rename income|expense "old" "new"
        category delete income|expense "name"  Удалить неиспользуемую категорию
        categories                          Список категорий
        income "category" amount [date|-] ["note"]
        expense "category" amount [date|-] ["note"]
        transfer login amount [date|-] ["note"]  Перевод другому пользователю
        budget set "category" amount [YYYY-MM]  Месячный лимит расходов
        budget remove "category" [YYYY-MM]  Удалить лимит
        balance                             Текущий общий баланс
        report [YYYY-MM|-] ["path.txt"]     Отчёт за месяц; необязательная запись в файл
        stats income|expense [from to ["cat1" "cat2" ...]]
                                            Сумма и категории за период включительно
        history                             Все операции и переводы
        export "path.json"                  Снимок кошелька без пароля
        import "path.json"                  Замена кошелька после подтверждения «да»
        help                                Эта справка
        exit                                Сохранить и завершить (также EOF)
      Пароль запрашивается отдельно; аргументы с паролем запрещены.
      Даты: YYYY-MM-DD. По умолчанию дата — сегодня, месяц — текущий.
      Для примечания без даты: expense "Еда" 100 - "Обед в кафе".
      Одно примечание вместо даты тоже допустимо; начинающееся с YYYY- — только после '-'.
      Границы stats: '-' означает отсутствие ограничения, например:
        stats expense - - "Еда" "Транспорт"
        stats income 2026-01-01 2026-12-31
      Сумма: 123.45 или 123,45, без разделителей тысяч и экспоненты.
      Многословные значения заключайте в одинарные или двойные кавычки.
      Обратный слеш экранирует кавычку, пробел или обратный слеш; подстановок нет.
      Экспорт и отчёт не перезаписывают файлы; папка текстового отчёта должна существовать.
      Все изменения сохраняются в JSON; импорт заменяет кошелёк после подтверждения.
      """;

  private void error(Exception e) {
    String message =
        e instanceof DateTimeException
            ? "Неверная дата или месяц. Используйте YYYY-MM-DD или YYYY-MM; дата должна существовать."
            : e.getMessage();
    output.println(
        "Ошибка: " + ReportRenderer.text(message == null ? "операция не выполнена." : message));
    output.flush();
  }
}
