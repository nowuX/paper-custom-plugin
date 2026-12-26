package dev.customplugin.lobby;

import dev.customplugin.CustomPlugin;
import java.util.Locale;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.persistence.PersistentDataType;

/** Remembers where each player left survival. Stored inside the player's own save file. */
public final class SurvivalReturn implements Listener {

    private final Worlds worlds;
    private final NamespacedKey key;

    public SurvivalReturn(CustomPlugin plugin, Worlds worlds) {
        this.worlds = worlds;
        key = new NamespacedKey(plugin, "survival_location");
    }

    public void send(Player player) {
        player.teleportAsync(lastLocation(player));
    }

    public boolean hasLocation(Player player) {
        return player.getPersistentDataContainer().has(key);
    }

    public void remember(Player player) {
        if (!player.isDead()) {
            remember(player, player.getLocation());
        }
    }

    private void remember(Player player, Location location) {
        if (worlds.isSurvival(location.getWorld())) {
            player.getPersistentDataContainer().set(key, PersistentDataType.STRING, String.format(Locale.ROOT,
                "%s;%.3f;%.3f;%.3f;%.1f;%.1f", location.getWorld().getKey(), location.getX(), location.getY(),
                location.getZ(), location.getYaw(), location.getPitch()));
        }
    }

    private Location lastLocation(Player player) {
        String stored = player.getPersistentDataContainer().get(key, PersistentDataType.STRING);
        if (stored == null) {
            return worlds.survivalSpawn();
        }
        String[] parts = stored.split(";");
        NamespacedKey name = NamespacedKey.fromString(parts[0]);
        World world = name == null ? null : Bukkit.getWorld(name);
        if (world == null) {
            return worlds.survivalSpawn();
        }
        Location location = new Location(world, Double.parseDouble(parts[1]), Double.parseDouble(parts[2]),
            Double.parseDouble(parts[3]), Float.parseFloat(parts[4]), Float.parseFloat(parts[5]));
        // The border may be smaller now than when the player left, and it kills those outside.
        return world.getWorldBorder().isInside(location) ? location : worlds.survivalSpawn();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onTeleport(PlayerTeleportEvent event) {
        if (!event.getPlayer().isDead() && !worlds.isSurvival(event.getTo().getWorld())) {
            remember(event.getPlayer(), event.getFrom());
        }
    }

    @EventHandler
    void onQuit(PlayerQuitEvent event) {
        remember(event.getPlayer());
    }
}
