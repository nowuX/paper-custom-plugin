package dev.customplugin.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AuthTest {

    @TempDir
    Path folder;

    @Test
    void verifiesOnlyTheRightPassword() {
        String stored = Passwords.hash("correcta#1");
        assertTrue(Passwords.matches("correcta#1", stored));
        assertFalse(Passwords.matches("Correcta#1", stored));
        assertNotEquals(stored, Passwords.hash("correcta#1"));
    }

    @Test
    void accountsSurviveARestartAndIgnoreCase() {
        Path file = folder.resolve("accounts.yml");
        UUID premium = UUID.randomUUID();
        Accounts accounts = new Accounts(file);
        assertTrue(accounts.create("Juan", "hash"));
        accounts.setPremium("Juan", premium);

        Accounts reopened = new Accounts(file);
        assertFalse(reopened.create("JUAN", "other"));
        assertEquals(new Accounts.Account("Juan", "hash", premium), reopened.find("juan"));
        reopened.setPremium("Juan", null);
        assertNull(new Accounts(file).find("Juan").premium());
    }

    @Test
    void premiumAccountsNeedNoPasswordAndCannotTakeANameInUse() {
        Path file = folder.resolve("accounts.yml");
        UUID premium = UUID.randomUUID();
        Accounts accounts = new Accounts(file);
        assertTrue(accounts.createPremium("Juan", premium));
        assertFalse(accounts.create("juan", "hash"));
        assertEquals(new Accounts.Account("Juan", null, premium), new Accounts(file).find("Juan"));

        accounts.create("Pedro", "hash");
        assertFalse(accounts.createPremium("Pedro", premium));
        assertNull(accounts.find("Pedro").premium());
    }

    @Test
    void refusesToStartWithADamagedAccountFile() throws Exception {
        Path file = folder.resolve("accounts.yml");
        Files.writeString(file, "juan: [broken");
        assertThrows(IllegalStateException.class, () -> new Accounts(file));
    }

    @Test
    void hidesPasswordsFromTheLog() {
        assertTrue(PasswordLogFilter.isSensitive("Juan issued server command: /login secreta"));
        assertTrue(PasswordLogFilter.isSensitive("Juan issued server command: /customplugin:reg a a"));
        assertFalse(PasswordLogFilter.isSensitive("Juan issued server command: /list"));
    }
}
