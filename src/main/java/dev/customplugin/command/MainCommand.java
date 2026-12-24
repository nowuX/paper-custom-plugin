package dev.customplugin.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.tree.LiteralCommandNode;
import dev.customplugin.CustomPlugin;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

/** {@code /customplugin} shows the version and {@code /customplugin reload} rereads config.yml. */
public final class MainCommand {

    private MainCommand() {
    }

    public static LiteralCommandNode<CommandSourceStack> create(CustomPlugin plugin) {
        return Commands.literal("customplugin")
            .requires(source -> source.getSender().hasPermission("customplugin.admin"))
            .executes(context -> {
                context.getSource().getSender().sendMessage(Component.text(
                    plugin.getName() + " " + plugin.getPluginMeta().getVersion(), NamedTextColor.GOLD));
                return Command.SINGLE_SUCCESS;
            })
            .then(Commands.literal("reload").executes(context -> {
                plugin.reloadConfig();
                context.getSource().getSender().sendMessage(
                    Component.text("Configuración recargada.", NamedTextColor.GREEN));
                return Command.SINGLE_SUCCESS;
            }))
            .build();
    }
}
