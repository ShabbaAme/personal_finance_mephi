package core;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.Objects;
import java.util.UUID;

public record Budget(UUID categoryId, YearMonth month, BigDecimal limit) {
  public Budget {
    Objects.requireNonNull(categoryId, "Категория обязательна.");
    month = Rules.month(month);
    limit = Rules.money(limit, true);
  }
}
