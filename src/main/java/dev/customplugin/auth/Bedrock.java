package dev.customplugin.auth;

import java.util.UUID;
import org.bukkit.Bukkit;
import org.geysermc.floodgate.api.FloodgateApi;

/** Players that floodgate already verified with Xbox Live. */
final class Bedrock {

    private Bedrock() {
    }

    static boolean isVerified(UUID player) {
        return Bukkit.getPluginManager().isPluginEnabled("floodgate") && Lookup.isVerified(player);
    }

    /** Kept apart so floodgate classes load only when it is installed. */
    private static final class Lookup {

        static boolean isVerified(UUID player) {
            return FloodgateApi.getInstance().isFloodgatePlayer(player);
        }
    }
}
