package dev.customplugin.lobby;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.tree.LiteralCommandNode;
import dev.customplugin.CustomPlugin;
import dev.customplugin.Text;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

/** /lobby, /volver, and the rescue of players who fall off the lobby. */
public final class LobbyTravel implements Listener {

    /** Small enough to notice a step, large enough to ignore being nudged. */
    private static final double MAX_MOVE_SQUARED = 0.1 * 0.1;

    private final CustomPlugin plugin;
    private final Worlds worlds;
    private final SurvivalReturn survival;
    private final Map<UUID, Departure> departures = new HashMap<>();

    /** A /lobby countdown in progress. */
    private record Departure(Location start, ScheduledTask task) {
    }

    public LobbyTravel(CustomPlugin plugin, Worlds worlds, SurvivalReturn survival) {
        this.plugin = plugin;
        this.worlds = worlds;
        this.survival = survival;
    }

    public void register(Commands commands) {
        commands.register(command("lobby", this::goToLobby), "Vuelve al lobby");
        commands.register(command("volver", this::goBack), "Vuelve a donde estabas en survival");
    }

    private static LiteralCommandNode<CommandSourceStack> command(String name, Consumer<Player> action) {
        return Commands.literal(name)
            .requires(source -> source.getSender() instanceof Player)
            .executes(context -> {
                action.accept((Player) context.getSource().getSender());
                return Command.SINGLE_SUCCESS;
            })
            .build();
    }

    private void goToLobby(Player player) {
        if (worlds.isLobby(player.getWorld())) {
            player.sendMessage(Text.of("<red>Ya estás en el lobby."));
            return;
        }
        if (departures.containsKey(player.getUniqueId())) {
            player.sendMessage(Text.of("<red>Ya hay un teletransporte en curso."));
            return;
        }
        int seconds = plugin.getConfig().getInt("lobby.wait-seconds", 5);
        if (seconds <= 0) {
            player.teleportAsync(worlds.lobbySpawn());
            return;
        }
        player.sendMessage(Text.of("<yellow>Teletransporte en " + seconds + " segundos. No te muevas."));
        ScheduledTask task = player.getScheduler().runDelayed(plugin, countdown -> {
            departures.remove(player.getUniqueId());
            player.teleportAsync(worlds.lobbySpawn());
        }, null, seconds * 20L);
        departures.put(player.getUniqueId(), new Departure(player.getLocation(), task));
    }

    private void goBack(Player player) {
        if (worlds.isSurvival(player.getWorld())) {
            player.sendMessage(Text.of("<red>Ya estás en survival."));
            return;
        }
        boolean remembered = survival.hasLocation(player);
        survival.send(player);
        player.sendMessage(Text.of(remembered ? "<green>Has regresado a tu última ubicación."
            : "<yellow>No había una ubicación guardada. Has aparecido en survival."));
    }

    private void cancel(Player player, String reason) {
        Departure departure = departures.remove(player.getUniqueId());
        if (departure != null) {
            departure.task().cancel();
            player.sendMessage(Text.of("<red>Teletransporte cancelado: " + reason));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onMove(PlayerMoveEvent event) {
        Departure departure = departures.get(event.getPlayer().getUniqueId());
        if (departure != null && departure.start().distanceSquared(event.getTo()) > MAX_MOVE_SQUARED) {
            cancel(event.getPlayer(), "te has movido.");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onTeleport(PlayerTeleportEvent event) {
        cancel(event.getPlayer(), "te has movido.");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player) {
            cancel(player, "has recibido daño.");
        }
    }

    @EventHandler
    void onQuit(PlayerQuitEvent event) {
        Departure departure = departures.remove(event.getPlayer().getUniqueId());
        if (departure != null) {
            departure.task().cancel();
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
