package dev.customplugin.lobby;

import dev.customplugin.CustomPlugin;
import dev.customplugin.Messages;
import dev.customplugin.command.PlayerCommands;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

/** /lobby, /volver, and the rescue of players who fall off the lobby. */
public final class LobbyTravel implements Listener {

    /** Small enough to notice a step, large enough to ignore being nudged. */
    private static final double MAX_MOVE_SQUARED = 0.1 * 0.1;

    private final CustomPlugin plugin;
    private final Messages messages;
    private final Worlds worlds;
    private final SurvivalReturn survival;
    private final Map<UUID, Departure> departures = new HashMap<>();

    /** A /lobby countdown in progress. */
    private record Departure(Location start, ScheduledTask task) {
    }

    public LobbyTravel(CustomPlugin plugin, Worlds worlds, SurvivalReturn survival) {
        this.plugin = plugin;
        messages = plugin.messages();
        this.worlds = worlds;
        this.survival = survival;
    }

    public void register(Commands commands) {
        commands.register(PlayerCommands.simple("lobby", this::goToLobby).build(), messages.raw("commands.lobby"));
        commands.register(PlayerCommands.simple("volver", this::goBack).build(),
            messages.raw("commands.volver"));
    }

    private void goToLobby(Player player) {
        if (worlds.isLobby(player.getWorld())) {
            messages.send(player, "lobby.already-there");
            return;
        }
        if (departures.containsKey(player.getUniqueId())) {
            messages.send(player, "lobby.already-leaving");
            return;
        }
        int seconds = plugin.getConfig().getInt("lobby.wait-seconds");
        if (seconds <= 0) {
            player.teleportAsync(worlds.lobbySpawn());
            return;
        }
        messages.send(player, "lobby.countdown", Placeholder.unparsed("seconds", String.valueOf(seconds)));
        ScheduledTask task = player.getScheduler().runDelayed(plugin, countdown -> {
            departures.remove(player.getUniqueId());
            player.teleportAsync(worlds.lobbySpawn());
        }, null, seconds * 20L);
        departures.put(player.getUniqueId(), new Departure(player.getLocation(), task));
    }

    private void goBack(Player player) {
        if (worlds.isSurvival(player.getWorld())) {
            messages.send(player, "lobby.already-in-survival");
            return;
        }
        boolean remembered = survival.hasLocation(player);
        survival.send(player);
        messages.send(player, remembered ? "lobby.returned" : "lobby.returned-to-spawn");
    }

    private void cancel(Player player, String message) {
        Departure departure = departures.remove(player.getUniqueId());
        if (departure != null) {
            departure.task().cancel();
            messages.send(player, message);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onMove(PlayerMoveEvent event) {
        Departure departure = departures.get(event.getPlayer().getUniqueId());
        if (departure != null && departure.start().distanceSquared(event.getTo()) > MAX_MOVE_SQUARED) {
            cancel(event.getPlayer(), "lobby.cancelled-moved");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onTeleport(PlayerTeleportEvent event) {
        cancel(event.getPlayer(), "lobby.cancelled-moved");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player) {
            cancel(player, "lobby.cancelled-damage");
        }
    }

    @EventHandler
    void onQuit(PlayerQuitEvent event) {
        Departure departure = departures.remove(event.getPlayer().getUniqueId());
        if (departure != null) {
            departure.task().cancel();
        }
    }

    /** Without this, a bed in survival would take the player out of the lobby. */
    @EventHandler
    void onRespawn(PlayerRespawnEvent event) {
        if (worlds.isLobby(event.getPlayer().getWorld())) {
            event.setRespawnLocation(worlds.lobbySpawn());
        }
    }

    /** Nothing can be built below the minimum height, so anyone there is falling into the void. */
    @EventHandler(ignoreCancelled = true)
    void onFall(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        if (event.getTo().getY() < player.getWorld().getMinHeight() && worlds.isLobby(player.getWorld())
            && player.getGameMode() != GameMode.SPECTATOR) {
            player.setFallDistance(0);
            event.setTo(worlds.lobbySpawn());
        }
    }
}
