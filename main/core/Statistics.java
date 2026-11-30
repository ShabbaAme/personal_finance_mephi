package core;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public record Statistics(BigDecimal total, Map<String, BigDecimal> byCategory, int count) {
  public Statistics {
    byCategory = Collections.unmodifiableMap(new LinkedHashMap<>(byCategory));
  }
}
