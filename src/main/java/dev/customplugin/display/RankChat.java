package dev.customplugin.display;

import dev.customplugin.CustomPlugin;
import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

/** Shows the rank before the name in chat. */
public final class RankChat implements Listener {

    private final CustomPlugin plugin;
    private final Ranks ranks;

    public RankChat(CustomPlugin plugin, Ranks ranks) {
        this.plugin = plugin;
        this.ranks = ranks;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    void onChat(AsyncChatEvent event) {
        String format = plugin.getConfig().getString("chat-format", "");
        if (format.isEmpty()) {
            return;
        }
        // The message goes in as a component, so players cannot use formatting tags.
        event.renderer(ChatRenderer.viewerUnaware((source, name, message) -> MiniMessage.miniMessage().deserialize(
            format, Placeholder.component("rank", ranks.prefix(source)), Placeholder.unparsed("player", source.getName()),
            Placeholder.component("message", message))));
    }
}
