package dev.customplugin.listener;

import dev.customplugin.CustomPlugin;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

public final class JoinListener implements Listener {

    private final CustomPlugin plugin;

    public JoinListener(CustomPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        String message = plugin.getConfig().getString("join-message", "");
        if (!message.isEmpty()) {
            event.getPlayer().sendMessage(MiniMessage.miniMessage().deserialize(message,
                Placeholder.unparsed("player", event.getPlayer().getName())));
        }
    }
}
