package infra;

import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import core.Account;
import core.Rules;
import core.Store;
import core.Transaction;
import core.Wallet;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;

public final class JsonFileStorage implements Store {
  private static final ObjectMapper MAPPER =
      JsonMapper.builder()
          .addModule(new JavaTimeModule())
          .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
          .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
          .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
          .enable(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES)
          .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
          .enable(DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS)
          .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
          .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
          .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
          .enable(SerializationFeature.INDENT_OUTPUT)
          .build();
  private final Path file;

  public JsonFileStorage(Path file) {
    this.file = Objects.requireNonNull(file).toAbsolutePath().normalize();
  }

  @Override
  public Map<String, Account> load() throws IOException {
    if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) return Map.of();
    try {
      StoreDocument document = MAPPER.readValue(file.toFile(), StoreDocument.class);
      if (document == null || document.version() != 1) {
        throw new IllegalArgumentException("Неподдерживаемая версия хранилища");
      }
      Map<String, Account> accounts = Map.copyOf(document.accounts());
      checkAccounts(accounts);
      return accounts;
    } catch (IOException | RuntimeException e) {
      throw new IOException("Не удалось прочитать хранилище " + file + ": " + e.getMessage(), e);
    }
  }

  @Override
  public void save(Map<String, Account> accounts) throws IOException {
    try {
      Map<String, Account> snapshot = Map.copyOf(accounts);
      checkAccounts(snapshot);
      writeAtomically(new StoreDocument(1, new TreeMap<>(snapshot)));
    } catch (IOException | RuntimeException e) {
      throw new IOException("Не удалось сохранить хранилище " + file + ": " + e.getMessage(), e);
    }
  }

  public void exportWallet(Wallet wallet, Path destination) throws IOException {
    try {
      byte[] content =
          MAPPER.writeValueAsBytes(new WalletDocument(1, Objects.requireNonNull(wallet)));
      Path target = destination.toAbsolutePath();
      Files.createDirectories(target.getParent());
      Files.write(target, content, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
    } catch (IOException | RuntimeException e) {
      throw new IOException("Не удалось экспортировать кошелёк: " + e.getMessage(), e);
    }
  }

  public Wallet importWallet(Path source) throws IOException {
    try {
      WalletDocument document = MAPPER.readValue(source.toFile(), WalletDocument.class);
      if (document == null || document.version() != 1) {
        throw new IllegalArgumentException("Неподдерживаемая версия снимка");
      }
      // Jackson вызывает конструкторы моделей: все поля и ссылки уже проверены ими.
      return Objects.requireNonNull(document.wallet(), "Отсутствует кошелёк");
    } catch (IOException | RuntimeException e) {
      throw new IOException("Не удалось импортировать кошелёк: " + e.getMessage(), e);
    }
  }

  private void writeAtomically(StoreDocument document) throws IOException {
    byte[] content = MAPPER.writeValueAsBytes(document);
    Files.createDirectories(file.getParent());
    Path temporary = Files.createTempFile(file.getParent(), ".finance-", ".tmp");
    try {
      Files.write(temporary, content);
      Files.move(
          temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    } finally {
      Files.deleteIfExists(temporary);
    }
  }

  private static void checkAccounts(Map<String, Account> accounts) {
    for (String login : accounts.keySet()) Rules.login(login);
    checkTransfers(accounts);
  }

  private static void checkTransfers(Map<String, Account> accounts) {
    Map<UUID, List<TransferEntry>> transfers = new HashMap<>();
    for (var account : accounts.entrySet()) {
      for (Transaction transaction : account.getValue().wallet().transactions()) {
        UUID id = transaction.transferId();
        if (id == null) continue;
        List<TransferEntry> entries = transfers.get(id);
        if (entries == null) {
          entries = new ArrayList<>();
          transfers.put(id, entries);
        }
        entries.add(new TransferEntry(account.getKey(), transaction));
      }
    }
    for (List<TransferEntry> entries : transfers.values()) {
      if (entries.size() != 2) {
        throw new IllegalArgumentException("У перевода должны быть две операции.");
      }
      TransferEntry first = entries.get(0);
      TransferEntry second = entries.get(1);
      Transaction a = first.transaction();
      Transaction b = second.transaction();
      if (first.login().equals(second.login())
          || !first.login().equals(b.counterparty())
          || !second.login().equals(a.counterparty())
          || a.type() == b.type()
          || a.amount().compareTo(b.amount()) != 0
          || !a.date().equals(b.date())
          || !a.note().equals(b.note())) {
        throw new IllegalArgumentException("Несогласованные операции перевода.");
      }
    }
  }

  private record StoreDocument(int version, Map<String, Account> accounts) {}

  private record WalletDocument(int version, Wallet wallet) {}

  private record TransferEntry(String login, Transaction transaction) {}
}
