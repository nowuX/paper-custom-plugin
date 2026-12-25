package dev.customplugin.display;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/** Each player's rank, read from LuckPerms. Without LuckPerms nobody has one. */
public interface Ranks {

    static Ranks detect() {
        return Bukkit.getPluginManager().isPluginEnabled("LuckPerms") ? new LuckPermsRanks() : new Ranks() {
        };
    }

    /** The prefix followed by a space, or nothing. */
    default Component prefix(Player player) {
        return Component.empty();
    }

    /** The primary group's name. */
    default String group(Player player) {
        return "default";
    }

    /** Higher weights are listed first. */
    default int weight(Player player) {
        return 0;
    }
}
