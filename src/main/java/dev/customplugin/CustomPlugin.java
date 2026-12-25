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
import dev.customplugin.lobby.LobbyCompass;
import dev.customplugin.lobby.LobbyTravel;
import dev.customplugin.lobby.SurvivalReturn;
import dev.customplugin.lobby.Worlds;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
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
        auth = new AuthService(this, worlds, new Accounts(getDataPath().resolve("accounts.yml")));
        survival = new SurvivalReturn(this, worlds);

        logFilter.install();
        auth.enable();
        listen(auth);
        listen(new LimboGuard(auth, worlds));
        listen(new JoinListener(this));
        listen(survival);
        LobbyTravel travel = new LobbyTravel(this, worlds, survival);
        listen(travel);
        listen(new LobbyCompass(this, worlds, auth, new GameMenu(this, survival)));
        Ranks ranks = Ranks.detect();
        listen(new RankChat(this, ranks));
        if (getServer().getPluginManager().getPlugin("TAB") == null) {
            listen(new TabList(this, auth, ranks));
        } else {
            getSLF4JLogger().warn("TAB is installed, so it keeps control of the player list. Remove it to use ours.");
        }
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            event.registrar().register(MainCommand.create(this), "Plugin information and reload");
            AuthCommands.register(event.registrar(), auth);
            travel.register(event.registrar());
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
