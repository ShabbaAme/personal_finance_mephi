package core;

import java.util.Objects;
import java.util.UUID;

public record Category(UUID id, String name, OperationType type) {
  public Category {
    Objects.requireNonNull(id, "ID категории обязателен.");
    Objects.requireNonNull(type, "Тип категории обязателен.");
    name = Rules.text(name, "Название категории", 80);
  }
}
