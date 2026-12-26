package dev.customplugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

/** The texts in messages.yml. Those missing from the file come from the copy inside the jar. */
public final class Messages {

    public static final String FILE = "messages.yml";

    private final Plugin plugin;
    private final YamlConfiguration original;
    /** Read from the login and chat threads. */
    private volatile YamlConfiguration texts;

    public Messages(Plugin plugin) {
        this.plugin = plugin;
        try (Reader reader = new InputStreamReader(plugin.getResource(FILE), StandardCharsets.UTF_8)) {
            original = YamlConfiguration.loadConfiguration(reader);
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot read " + FILE + " from the jar", exception);
        }
        texts = original;
        try {
            reload();
        } catch (IOException | InvalidConfigurationException exception) {
            plugin.getSLF4JLogger().error("Cannot read {}, using the original texts", FILE, exception);
        }
    }

    /** Keeps the current texts if the file is broken. */
    void reload() throws IOException, InvalidConfigurationException {
        File file = new File(plugin.getDataFolder(), FILE);
        if (!file.exists()) {
            plugin.saveResource(FILE, false);
        }
        YamlConfiguration changed = new YamlConfiguration();
        changed.load(file);
        changed.setDefaults(original);
        texts = changed;
    }

    /** The unformatted text. An unknown key is returned as it is. */
    public String raw(String key) {
        String text = texts.getString(key);
        return text == null ? key : text;
    }

    public Component get(String key, TagResolver... tags) {
        return Text.of(raw(key), tags);
    }

    public void send(Audience audience, String key, TagResolver... tags) {
        if (!raw(key).isEmpty()) {
            audience.sendMessage(get(key, tags));
        }
    }
}
