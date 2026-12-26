package dev.customplugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.ParsingException;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;

public final class Text {

    private Text() {
    }

    /** Formats MiniMessage from the configuration. Whatever comes from players goes in the tags. */
    public static Component of(String miniMessage, TagResolver... tags) {
        try {
            return MiniMessage.miniMessage().deserialize(miniMessage, tags);
        } catch (ParsingException exception) {
            // Old color codes, for example. Showing the text as written reveals the mistake without breaking anything.
            return Component.text(miniMessage);
        }
    }

    /** Item names and lore are italic unless told otherwise. */
    public static Component item(String miniMessage) {
        return of(miniMessage).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }
}
