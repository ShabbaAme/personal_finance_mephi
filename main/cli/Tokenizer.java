package cli;

import java.util.ArrayList;
import java.util.List;

public final class Tokenizer {
  private Tokenizer() {}

  public static List<String> tokenize(String line) {
    List<String> tokens = new ArrayList<>();
    StringBuilder token = new StringBuilder();
    char quote = 0;
    boolean started = false;
    for (int i = 0; i < line.length(); i++) {
      char c = line.charAt(i);
      if (c == '\\') {
        if (++i == line.length()) {
          throw new IllegalArgumentException(
              "Незавершённая escape-последовательность: обратный слеш в конце строки.");
        }
        char next = line.charAt(i);
        if (next != '\\' && next != '\"' && next != '\'' && !Character.isWhitespace(next)) {
          throw new IllegalArgumentException(
              "После обратного слеша допустимы только кавычки, пробел или обратный слеш.");
        }
        token.append(next);
        started = true;
      } else if (quote != 0) {
        if (c == quote) quote = 0;
        else token.append(c);
      } else if (c == '\"' || c == '\'') {
        quote = c;
        started = true;
      } else if (Character.isWhitespace(c)) {
        if (started) {
          tokens.add(token.toString());
          token.setLength(0);
          started = false;
        }
      } else {
        token.append(c);
        started = true;
      }
    }
    if (quote != 0) throw new IllegalArgumentException("Незакрытая кавычка.");
    if (started) tokens.add(token.toString());
    return List.copyOf(tokens);
  }
}
