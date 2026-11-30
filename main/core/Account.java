package core;

import java.util.Objects;

public record Account(String passwordHash, Wallet wallet) {
  public Account {
    passwordHash = Rules.text(passwordHash, "Хеш пароля", 1024);
    Objects.requireNonNull(wallet, "Кошелёк обязателен.");
  }
}
