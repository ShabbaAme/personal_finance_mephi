import cli.ConsoleCli;
import cli.ReportRenderer;
import core.FinanceService;
import infra.JsonFileStorage;
import infra.Pbkdf2PasswordHasher;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;

/** Creates the service, file storage and console. */
public final class Main {
  private Main() {}

  public static void main(String[] args) {
    PrintWriter output = new PrintWriter(System.out, true, StandardCharsets.UTF_8);
    try (BufferedReader input =
        new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
      int status = run(args, input, output);
      if (status != 0) System.exit(status);
    } catch (IOException e) {
      output.println("Ошибка чтения: " + e.getMessage());
      System.exit(1);
    }
  }

  public static int run(String[] args, BufferedReader input, PrintWriter output) {
    try {
      if (args.length == 1 && args[0].equals("--help")) {
        output.println(
            "Запуск: java -jar personal-finance-1.0.0.jar [--data-dir PATH]\nПо умолчанию: ./data/accounts.json. Команды: help после запуска.");
        return 0;
      }
      if (args.length != 0
          && (args.length != 2 || !args[0].equals("--data-dir") || args[1].isBlank())) {
        throw new IllegalArgumentException(
            "Запуск: java -jar personal-finance-1.0.0.jar [--data-dir PATH]");
      }
      Path file =
          Path.of(args.length == 0 ? "data" : args[1]).toAbsolutePath().resolve("accounts.json");
      JsonFileStorage storage = new JsonFileStorage(file);
      FinanceService service =
          new FinanceService(storage, new Pbkdf2PasswordHasher(), Clock.systemDefaultZone());
      return new ConsoleCli(service, storage, input, output, file).run();
    } catch (IOException | IllegalArgumentException e) {
      output.println("Ошибка: " + ReportRenderer.text(e.getMessage()));
      return 1;
    } finally {
      output.flush();
    }
  }
}
