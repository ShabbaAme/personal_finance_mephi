package core;

import java.io.IOException;
import java.util.Map;

public interface Store {
  Map<String, Account> load() throws IOException;

  void save(Map<String, Account> accounts) throws IOException;
}
