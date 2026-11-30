package core;

import static org.junit.jupiter.api.Assertions.*;
import static support.TestSupport.*;

import java.io.IOException;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import support.TestSupport.FakePasswordHasher;
import support.TestSupport.FakeStore;

class FinanceAuthenticationTest {
  FakeStore store;
  FinanceService service;

  @BeforeEach
  void setUp() throws IOException {
    store = new FakeStore();
    service = new FinanceService(store, new FakePasswordHasher(), CLOCK);
  }

  @AfterEach
  void close() throws IOException {
    store.saveFail = false;
    service.close();
  }

  private void register() throws IOException {
    service.register("alice", password());
  }

  private void login() throws IOException {
    service.login("alice", password());
  }

  private static void cleared(char[] password) {
    assertArrayEquals(new char[password.length], password);
  }

  @Test
  void registrationPersistsWithoutLoginAndClearsPassword() throws IOException {
    char[] password = password();
    service.register("alice", password);
    cleared(password);
    assertNull(service.currentLogin());
    assertEquals(Wallet.empty(), store.saved.get("alice").wallet());
    assertTrue(store.saved.get("alice").passwordHash().startsWith("test-only:"));
  }

  @Test
  void loginClearsPasswordAndLogoutEndsSession() throws IOException {
    register();
    char[] password = password();
    service.login("alice", password);
    cleared(password);
    assertEquals("alice", service.currentLogin());
    assertEquals(Wallet.empty(), service.wallet());
    service.logout();
    assertNull(service.currentLogin());
    assertThrows(IllegalArgumentException.class, service::wallet);
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {"short", "        ", "wrong-password"})
  void wrongPasswordDoesNotAuthenticateAndIsCleared(String value) throws IOException {
    register();
    char[] password = value == null ? null : value.toCharArray();
    assertThrows(IllegalArgumentException.class, () -> service.login("alice", password));
    if (password != null) cleared(password);
    assertNull(service.currentLogin());
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {"short", "        "})
  void invalidRegistrationPasswordIsNotSaved(String value) {
    char[] password = value == null ? null : value.toCharArray();
    assertThrows(IllegalArgumentException.class, () -> service.register("alice", password));
    if (password != null) cleared(password);
    assertTrue(store.saved.isEmpty());
  }

  @Test
  void rejectsOversizedPasswordAndClearsIt() {
    char[] password = "x".repeat(129).toCharArray();
    assertThrows(IllegalArgumentException.class, () -> service.register("alice", password));
    cleared(password);
  }

  @Test
  void duplicateAndInvalidLoginClearPasswords() throws IOException {
    register();
    for (String login : new String[] {"alice", "a!"}) {
      char[] password = password();
      assertThrows(IllegalArgumentException.class, () -> service.register(login, password));
      cleared(password);
    }
    assertEquals(1, store.saved.size());
  }

  @Test
  void authenticatedUserCannotLoginOrRegisterAgain() throws IOException {
    register();
    login();
    char[] registration = password();
    char[] login = password();
    assertThrows(IllegalArgumentException.class, () -> service.register("other", registration));
    assertThrows(IllegalArgumentException.class, () -> service.login("alice", login));
    cleared(registration);
    cleared(login);
    assertEquals("alice", service.currentLogin());
  }

  @Test
  void registrationIoFailureIsAtomicAndClearsPassword() throws IOException {
    store.saveFail = true;
    char[] password = password();
    assertThrows(IOException.class, () -> service.register("alice", password));
    cleared(password);
    assertEquals(Map.of(), store.saved);
    store.saveFail = false;
    register();
    login();
    assertEquals("alice", service.currentLogin());
  }

  @Test
  void loginReloadsStateAndClearsPasswordOnIoFailure() throws IOException {
    register();
    store.loadFail = true;
    char[] password = password();
    assertThrows(IOException.class, () -> service.login("alice", password));
    cleared(password);
    assertNull(service.currentLogin());
    store.loadFail = false;
    var replacement = sampleWallet();
    store.saved.put("alice", new Account(store.saved.get("alice").passwordHash(), replacement));
    login();
    assertEquals(replacement, service.wallet());
  }

  @Test
  void failedLogoutKeepsSessionActive() throws IOException {
    register();
    login();
    store.saveFail = true;
    assertThrows(IOException.class, service::logout);
    assertEquals("alice", service.currentLogin());
    assertEquals(Wallet.empty(), service.wallet());
  }

  @Test
  void accountsHaveIsolatedWallets() throws IOException {
    register();
    service.register("bob", password());
    login();
    service.addCategory(OperationType.INCOME, "Only Alice");
    service.logout();
    service.login("bob", password());
    assertEquals(Wallet.empty(), service.wallet());
    service.logout();
    login();
    assertEquals("Only Alice", service.wallet().categories().getFirst().name());
  }

  @Test
  void unauthenticatedOperationsAreRejected() {
    assertThrows(IllegalArgumentException.class, service::balance);
    assertThrows(IllegalArgumentException.class, service::logout);
    assertThrows(
        IllegalArgumentException.class, () -> service.addCategory(OperationType.INCOME, "Salary"));
    assertThrows(IllegalArgumentException.class, () -> service.replaceWallet(Wallet.empty()));
  }

  @Test
  void todayUsesInjectedClock() {
    assertEquals(DATE, service.today());
  }
}
