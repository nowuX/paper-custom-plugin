package dev.customplugin.auth;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.UUID;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

/** Registered players, keyed by lower-case name. Safe to use from any thread. */
public final class Accounts {

    /**
     * {@code premium} is the Mojang id, or null while the account uses its password. {@code hash} is null for
     * premium players who never chose a password. At least one of them is always set.
     */
    record Account(String name, String hash, UUID premium) {
    }

    private final Path file;
    private final YamlConfiguration data = new YamlConfiguration();

    public Accounts(Path file) {
        this.file = file;
        if (Files.exists(file)) {
            try {
                data.loadFromString(Files.readString(file));
            } catch (IOException | InvalidConfigurationException e) {
                // Starting empty would let anyone register the existing names.
                throw new IllegalStateException("Cannot read " + file, e);
            }
        }
    }

    static String id(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    synchronized Account find(String name) {
        String storedName = data.getString(id(name) + ".name");
        if (storedName == null) {
            return null;
        }
        String premium = data.getString(id(name) + ".premium");
        return new Account(storedName, data.getString(id(name) + ".hash"),
            premium == null ? null : UUID.fromString(premium));
    }

    /** Returns false when the name was already taken. */
    synchronized boolean create(String name, String hash) {
        return add(name, "hash", hash);
    }

    /** Creates an account without a password. Returns false when the name was already taken. */
    synchronized boolean createPremium(String name, UUID premium) {
        return add(name, "premium", premium.toString());
    }

    private boolean add(String name, String key, String value) {
        if (find(name) != null) {
            return false;
        }
        data.set(id(name) + ".name", name);
        data.set(id(name) + "." + key, value);
        save();
        return true;
    }

    synchronized void setPassword(String name, String hash) {
        data.set(id(name) + ".hash", hash);
        save();
    }

    synchronized void setPremium(String name, UUID premium) {
        data.set(id(name) + ".premium", premium == null ? null : premium.toString());
        save();
    }

    private void save() {
        try {
            Files.createDirectories(file.getParent());
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(temp, data.saveToString());
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
