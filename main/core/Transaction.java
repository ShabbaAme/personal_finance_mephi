package core;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

public record Transaction(
    UUID id,
    OperationType type,
    UUID categoryId,
    BigDecimal amount,
    LocalDate date,
    String note,
    UUID transferId,
    String counterparty) {
  public Transaction {
    Objects.requireNonNull(id, "ID операции обязателен.");
    Objects.requireNonNull(type, "Тип операции обязателен.");
    Objects.requireNonNull(categoryId, "Категория обязательна.");
    amount = Rules.money(amount, false);
    date = Rules.date(date);
    if (note == null) note = "";
    if (!note.isEmpty()) note = Rules.text(note, "Примечание", 300);
    if ((transferId == null) != (counterparty == null)) {
      throw new IllegalArgumentException("Перевод должен содержать ID и контрагента.");
    }
    if (counterparty != null) counterparty = Rules.login(counterparty);
  }
}
