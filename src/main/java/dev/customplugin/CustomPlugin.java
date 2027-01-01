package dev.customplugin;

import dev.customplugin.auth.Accounts;
import dev.customplugin.auth.AuthCommands;
import dev.customplugin.auth.AuthService;
import dev.customplugin.auth.LimboGuard;
import dev.customplugin.auth.PasswordLogFilter;
import dev.customplugin.command.MainCommand;
import dev.customplugin.display.RankChat;
import dev.customplugin.display.Ranks;
import dev.customplugin.display.TabList;
import dev.customplugin.listener.JoinListener;
import dev.customplugin.lobby.GameMenu;
import dev.customplugin.lobby.Inventories;
import dev.customplugin.lobby.LobbyCompass;
import dev.customplugin.lobby.LobbyTravel;
import dev.customplugin.lobby.SurvivalReturn;
import dev.customplugin.lobby.Worlds;
import dev.customplugin.staff.Mutes;
import dev.customplugin.staff.StaffCommands;
import dev.customplugin.staff.Vanish;
import dev.customplugin.survival.GroundItems;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import java.io.File;
import java.io.IOException;
import java.util.List;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

public final class CustomPlugin extends JavaPlugin {

    private final PasswordLogFilter logFilter = new PasswordLogFilter();
    private Messages messages;
    private AuthService auth;
    private SurvivalReturn survival;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        if (getServer().getPluginManager().getPlugin("NewLogin") != null) {
            getSLF4JLogger().error("NewLogin also provides /login and /register. Remove it to use CustomPlugin.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        messages = new Messages(this);
        Worlds worlds = new Worlds(this);
        worlds.createLimbo();
        worlds.loadLobby();
        worlds.applyRules();
        worlds.applyBorders();
        Vanish vanish = new Vanish(messages);
        auth = new AuthService(this, worlds, new Accounts(getDataPath().resolve("accounts.yml")), vanish);
        survival = new SurvivalReturn(this, worlds);

        logFilter.install();
        auth.enable();
        listen(auth);
        listen(new LimboGuard(auth, worlds, messages));
        if (getServer().getPluginManager().getPlugin("Multiverse-Inventories") == null) {
            listen(new Inventories(this, worlds));
        } else {
            getSLF4JLogger().warn("Multiverse-Inventories is installed, so it keeps control of the inventories. "
                + "Remove it to use ours.");
        }
        listen(new JoinListener(this));
        listen(survival);
        new GroundItems(this, worlds);
        LobbyTravel travel = new LobbyTravel(this, worlds, survival);
        listen(travel);
        Mutes mutes = new Mutes(this);
        StaffCommands staff = new StaffCommands(auth, vanish, messages);
        List.of(mutes, vanish, staff).forEach(this::listen);
        listen(new LobbyCompass(this, worlds, auth, new GameMenu(this, survival)));
        Ranks ranks = Ranks.detect();
        listen(new RankChat(this, ranks));
        if (getServer().getPluginManager().getPlugin("TAB") == null) {
            listen(new TabList(this, auth, worlds, ranks, vanish));
        } else {
            getSLF4JLogger().warn("TAB is installed, so it keeps control of the player list. Remove it to use ours.");
        }
        if (getServer().getPluginManager().getPlugin("Essentials") != null) {
            getSLF4JLogger().warn("Essentials is installed, and its /mute, /invsee, /fly and /vanish replace ours. "
                + "Remove it to use ours.");
        }
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            event.registrar().register(MainCommand.create(this), messages.raw("commands.customplugin"));
            AuthCommands.register(event.registrar(), auth, messages);
            travel.register(event.registrar());
            mutes.register(event.registrar());
            staff.register(event.registrar());
        });
    }

    @Override
    public void onDisable() {
        if (auth != null) {
            getServer().getOnlinePlayers().forEach(survival::remember);
            auth.disable();
        }
        logFilter.uninstall();
    }

    public Messages messages() {
        return messages;
    }

    /** Rereads both files, or neither if one is broken. */
    public void reload(Audience sender) {
        String reading = "config.yml";
        try {
            saveDefaultConfig();
            new YamlConfiguration().load(new File(getDataFolder(), reading));
            reading = Messages.FILE;
            messages.reload();
        } catch (IOException | InvalidConfigurationException exception) {
            messages.send(sender, "reload-failed", Placeholder.unparsed("file", reading),
                Placeholder.unparsed("error", String.valueOf(exception.getMessage())));
            return;
        }
        reloadConfig();
        messages.send(sender, "reloaded");
    }

    private void listen(Listener listener) {
        getServer().getPluginManager().registerEvents(listener, this);
    }
}
