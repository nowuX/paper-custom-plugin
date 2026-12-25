package dev.customplugin.staff;

import dev.customplugin.Text;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/** Who is vanished, until they leave. AuthService is what shows and hides players, using {@link #hides}. */
public final class Vanish implements Listener {

    static final String PERMISSION = "customplugin.vanish";

    private static final Set<String> WHISPERS = Set.of("msg", "tell", "w");

    private final Set<UUID> vanished = new HashSet<>();

    public boolean isVanished(Player player) {
        return vanished.contains(player.getUniqueId());
    }

    /** Players who can vanish still see each other. */
    public boolean hides(Player player, Player viewer) {
        return isVanished(player) && !viewer.hasPermission(PERMISSION);
    }

    void toggle(Player player) {
        boolean now = vanished.add(player.getUniqueId());
        if (!now) {
            vanished.remove(player.getUniqueId());
        }
        // Otherwise the others could not skip the night.
        player.setSleepingIgnored(now);
        player.sendMessage(Text.of(now ? "<green>Ahora eres invisible. Tus mensajes en el chat sí se ven."
            : "<yellow>Vuelves a ser visible."));
    }

    /** Items flying towards nobody would give the player away. */
    @EventHandler(ignoreCancelled = true)
    void onPickup(EntityPickupItemEvent event) {
        event.setCancelled(event.getEntity() instanceof Player player && isVanished(player));
    }

    @EventHandler(ignoreCancelled = true)
    void onTarget(EntityTargetLivingEntityEvent event) {
        event.setCancelled(event.getTarget() instanceof Player player && isVanished(player));
    }

    /** Vanilla would confirm that the message arrived. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onWhisper(PlayerCommandPreprocessEvent event) {
        String[] parts = event.getMessage().substring(1).split("\\s+", 3);
        String label = parts[0].toLowerCase(Locale.ROOT);
        Player target = parts.length > 1 ? Bukkit.getPlayerExact(parts[1]) : null;
        if (target != null && !target.equals(event.getPlayer()) && hides(target, event.getPlayer())
            && WHISPERS.contains(label.substring(label.indexOf(':') + 1))) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(Text.of("<red>Ese jugador no está conectado."));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    void onQuit(PlayerQuitEvent event) {
        if (vanished.remove(event.getPlayer().getUniqueId())) {
            event.quitMessage(null);
        }
    }
}
