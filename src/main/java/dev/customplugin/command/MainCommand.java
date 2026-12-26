package dev.customplugin.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.tree.LiteralCommandNode;
import dev.customplugin.CustomPlugin;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;

/** {@code /customplugin} shows the version and {@code /customplugin reload} rereads config.yml and messages.yml. */
public final class MainCommand {

    private MainCommand() {
    }

    public static LiteralCommandNode<CommandSourceStack> create(CustomPlugin plugin) {
        return Commands.literal("customplugin")
            .requires(source -> source.getSender().hasPermission("customplugin.admin"))
            .executes(context -> {
                plugin.messages().send(context.getSource().getSender(), "version",
                    Placeholder.unparsed("version", plugin.getPluginMeta().getVersion()));
                return Command.SINGLE_SUCCESS;
            })
            .then(Commands.literal("reload").executes(context -> {
                plugin.reload(context.getSource().getSender());
                return Command.SINGLE_SUCCESS;
            }))
            .build();
    }
}
