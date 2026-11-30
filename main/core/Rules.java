package core;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;

public final class Rules {
  private static final BigDecimal MAX = new BigDecimal("999999999999.99");

  private Rules() {}

  public static String text(String value, String field, int max) {
    if (value == null
        || value.isBlank()
        || value.length() > max
        || value.chars().anyMatch(Character::isISOControl)) {
      throw new IllegalArgumentException(
          field + ": требуется непустая строка до " + max + " символов.");
    }
    return value.strip();
  }

  public static String login(String value) {
    if (value == null || !value.matches("[a-zA-Z0-9_-]{3,32}")) {
      throw new IllegalArgumentException("Логин: 3–32 латинские буквы, цифры, _ или -.");
    }
    return value;
  }

  public static BigDecimal money(BigDecimal value, boolean zeroAllowed) {
    if (value == null
        || value.signum() < 0
        || (!zeroAllowed && value.signum() == 0)
        || value.compareTo(MAX) > 0) {
      throw new IllegalArgumentException(
          "Сумма должна быть "
              + (zeroAllowed ? "неотрицательной" : "положительной")
              + " и не более "
              + MAX
              + ".");
    }
    try {
      return value.setScale(2, RoundingMode.UNNECESSARY);
    } catch (ArithmeticException e) {
      throw new IllegalArgumentException(
          "Сумма должна содержать не более двух знаков после запятой.");
    }
  }

  public static BigDecimal parseMoney(String value, boolean zeroAllowed) {
    if (value == null || !value.matches("[0-9]{1,12}([.,][0-9]{1,2})?")) {
      throw new IllegalArgumentException(
          "Неверная сумма. Пример: 1500.50 (без разделителей тысяч).");
    }
    return money(new BigDecimal(value.replace(',', '.')), zeroAllowed);
  }

  public static LocalDate date(LocalDate date) {
    if (date == null || date.getYear() < 1900 || date.getYear() > 9999) {
      throw new IllegalArgumentException("Дата должна быть в диапазоне 1900–9999 гг.");
    }
    return date;
  }

  public static YearMonth month(YearMonth month) {
    if (month == null || month.getYear() < 1900 || month.getYear() > 9999) {
      throw new IllegalArgumentException("Месяц должен быть в диапазоне 1900–9999 гг.");
    }
    return month;
  }
}
