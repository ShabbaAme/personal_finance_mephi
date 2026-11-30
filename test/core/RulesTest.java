package core;

import static org.junit.jupiter.api.Assertions.*;
import static support.TestSupport.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class RulesTest {
  @ParameterizedTest
  @ValueSource(strings = {"abc", "User_123", "abc-def", "123", "abcdefghijklmnopqrstuvwxyz123456"})
  void acceptsValidLogins(String login) {
    assertEquals(login, Rules.login(login));
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(
      strings = {
        "ab",
        "with space",
        "кириллица",
        "a.b",
        "abc\n",
        "abcdefghijklmnopqrstuvwxyz1234567"
      })
  void rejectsInvalidLogins(String login) {
    assertThrows(IllegalArgumentException.class, () -> Rules.login(login));
  }

  @ParameterizedTest
  @CsvSource({
    "1,1.00",
    "1.2,1.20",
    "'1,25',1.25",
    "999999999999.99,999999999999.99",
    "00001.20,1.20"
  })
  void parsesExactMoney(String input, String expected) {
    assertEquals(money(expected), Rules.parseMoney(input, false));
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(
      strings = {
        "-1",
        "+1",
        "1e2",
        "1 000",
        " 1",
        "1 ",
        ".5",
        "1.",
        "1.234",
        "1000000000000",
        "NaN",
        "0"
      })
  void rejectsInvalidMoneyText(String value) {
    assertThrows(IllegalArgumentException.class, () -> Rules.parseMoney(value, false));
  }

  @ParameterizedTest
  @ValueSource(strings = {"-0.01", "0", "0.001", "1000000000000"})
  void rejectsInvalidPositiveAmounts(String value) {
    assertThrows(IllegalArgumentException.class, () -> Rules.money(new BigDecimal(value), false));
  }

  @Test
  void permitsZeroOnlyWhenRequestedAndNeverRounds() {
    assertEquals(money("0"), Rules.money(BigDecimal.ZERO, true));
    assertEquals(money("1.23"), Rules.money(new BigDecimal("1.2300"), false));
    assertThrows(IllegalArgumentException.class, () -> Rules.money(null, true));
    assertThrows(IllegalArgumentException.class, () -> Rules.money(new BigDecimal("1.231"), true));
  }

  @Test
  void stripsValidText() {
    assertEquals("Еда", Rules.text("  Еда  ", "name", 80));
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {" ", "bad\nname", "bad\tname", "abcd"})
  void rejectsInvalidText(String value) {
    assertThrows(IllegalArgumentException.class, () -> Rules.text(value, "name", 3));
  }

  @ParameterizedTest
  @ValueSource(ints = {1899, 10000})
  void rejectsDateAndMonthOutsideSupportedYears(int year) {
    assertThrows(IllegalArgumentException.class, () -> Rules.date(LocalDate.of(year, 1, 1)));
    assertThrows(IllegalArgumentException.class, () -> Rules.month(YearMonth.of(year, 1)));
  }

  @Test
  void acceptsDateAndMonthBoundariesAndRejectsNull() {
    for (int year : new int[] {1900, 9999}) {
      assertEquals(LocalDate.of(year, 1, 1), Rules.date(LocalDate.of(year, 1, 1)));
      assertEquals(YearMonth.of(year, 12), Rules.month(YearMonth.of(year, 12)));
    }
    assertThrows(IllegalArgumentException.class, () -> Rules.date(null));
    assertThrows(IllegalArgumentException.class, () -> Rules.month(null));
  }
}
