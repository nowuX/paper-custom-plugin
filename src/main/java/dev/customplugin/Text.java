package dev.customplugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;

public final class Text {

    private Text() {
    }

    /** Formats trusted MiniMessage. Never pass player input. */
    public static Component of(String miniMessage) {
        return MiniMessage.miniMessage().deserialize(miniMessage);
    }

    /** Item names and lore are italic unless told otherwise. */
    public static Component item(String miniMessage) {
        return of(miniMessage).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }
}
