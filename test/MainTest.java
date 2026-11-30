import static org.junit.jupiter.api.Assertions.*;

import java.io.BufferedReader;
import java.io.PrintWriter;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MainTest {
  @TempDir Path directory;

  @Test
  void startupRejectsCorruptionWithoutResettingFile() throws Exception {
    Path file = directory.resolve("accounts.json");
    Files.writeString(file, "not-json");
    StringWriter output = new StringWriter();
    assertEquals(
        1,
        Main.run(
            new String[] {"--data-dir", directory.toString()},
            new BufferedReader(new StringReader("exit\n")),
            new PrintWriter(output)));
    assertEquals("not-json", Files.readString(file));
    assertTrue(output.toString().contains("Ошибка"));
  }

  @Test
  void startupValidatesArguments() {
    assertEquals(
        1,
        Main.run(
            new String[] {"--oops"},
            new BufferedReader(new StringReader("")),
            new PrintWriter(new StringWriter())));
    assertEquals(
        0,
        Main.run(
            new String[] {"--help"},
            new BufferedReader(new StringReader("")),
            new PrintWriter(new StringWriter())));
  }
}
