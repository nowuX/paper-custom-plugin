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
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import java.util.List;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

public final class CustomPlugin extends JavaPlugin {

    private final PasswordLogFilter logFilter = new PasswordLogFilter();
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
        Worlds worlds = new Worlds(this);
        worlds.createLimbo();
        worlds.loadLobby();
        worlds.applyRules();
        Vanish vanish = new Vanish();
        auth = new AuthService(this, worlds, new Accounts(getDataPath().resolve("accounts.yml")), vanish);
        survival = new SurvivalReturn(this, worlds);

        logFilter.install();
        auth.enable();
        listen(auth);
        listen(new LimboGuard(auth, worlds));
        if (getServer().getPluginManager().getPlugin("Multiverse-Inventories") == null) {
            listen(new Inventories(this, worlds));
        } else {
            getSLF4JLogger().warn("Multiverse-Inventories is installed, so it keeps control of the inventories. "
                + "Remove it to use ours.");
        }
        listen(new JoinListener(this));
        listen(survival);
        LobbyTravel travel = new LobbyTravel(this, worlds, survival);
        listen(travel);
        Mutes mutes = new Mutes(this);
        StaffCommands staff = new StaffCommands(auth, vanish);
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
            event.registrar().register(MainCommand.create(this), "Plugin information and reload");
            AuthCommands.register(event.registrar(), auth);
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

    private void listen(Listener listener) {
        getServer().getPluginManager().registerEvents(listener, this);
    }
}
