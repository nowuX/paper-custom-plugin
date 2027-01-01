package dev.customplugin.survival;

import dev.customplugin.CustomPlugin;
import dev.customplugin.lobby.Worlds;
import java.util.List;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Item;

/** Removes the items lying on the ground of the survival worlds every few minutes, after warning the players there. */
public final class GroundItems {

    private static final int SECOND_TICKS = 20;

    private final CustomPlugin plugin;
    private final Worlds worlds;
    private int elapsedSeconds;

    public GroundItems(CustomPlugin plugin, Worlds worlds) {
        this.plugin = plugin;
        this.worlds = worlds;
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, SECOND_TICKS, SECOND_TICKS);
    }

    /** Reads the configuration every second, so a reload applies to the countdown in progress. */
    private void tick() {
        int interval = plugin.getConfig().getInt("ground-items.every-minutes") * 60;
        if (interval <= 0) {
            elapsedSeconds = 0;
            return;
        }
        List<Integer> warnings = plugin.getConfig().getIntegerList("ground-items.warn-seconds").stream()
            .filter(seconds -> seconds > 0 && seconds < interval).toList();
        elapsedSeconds++;
        int remaining = interval - elapsedSeconds;
        if (remaining <= 0) {
            elapsedSeconds = 0;
            remove(warnings.stream().mapToInt(Integer::intValue).max().orElse(0));
        } else if (warnings.contains(remaining)) {
            tell("ground-items.warning", Placeholder.unparsed("seconds", String.valueOf(remaining)));
        }
    }

    /** Items newer than the first warning stay, so nobody loses what they dropped after reading it. */
    private void remove(int minAgeSeconds) {
        int removed = 0;
        for (World world : Bukkit.getWorlds()) {
            if (!worlds.isSurvival(world)) {
                continue;
            }
            for (Item item : world.getEntitiesByClass(Item.class)) {
                // Items that never despawn or cannot be picked up are decoration from commands or other plugins.
                if (item.getTicksLived() >= minAgeSeconds * SECOND_TICKS
                    && !item.isUnlimitedLifetime() && item.canPlayerPickup()) {
                    removed += item.getItemStack().getAmount();
                    item.remove();
                }
            }
        }
        if (removed > 0) {
            plugin.getSLF4JLogger().info("Removed {} items from the ground", removed);
            tell("ground-items.removed", Placeholder.unparsed("amount", String.valueOf(removed)));
        }
    }

    private void tell(String message, TagResolver tag) {
        Bukkit.getOnlinePlayers().stream().filter(player -> worlds.isSurvival(player.getWorld()))
            .forEach(player -> plugin.messages().send(player, message, tag));
    }
}
