package dev.customplugin.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import dev.customplugin.Messages;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** Building blocks shared by the commands. */
public final class PlayerCommands {

    private PlayerCommands() {
    }

    /** A command that only players can run. */
    public static LiteralArgumentBuilder<CommandSourceStack> literal(String name) {
        return Commands.literal(name).requires(source -> source.getSender() instanceof Player);
    }

    public static LiteralArgumentBuilder<CommandSourceStack> simple(String name, Consumer<Player> action) {
        return literal(name).executes(context -> {
            action.accept((Player) context.getSource().getSender());
            return Command.SINGLE_SUCCESS;
        });
    }

    /** An online player's name. Players hidden from the sender, such as vanished staff, do not exist for it. */
    public static RequiredArgumentBuilder<CommandSourceStack, String> target(Messages messages,
                                                                              BiConsumer<CommandSender, Player> action) {
        return Commands.argument("player", StringArgumentType.word())
            .suggests((context, builder) -> {
                Bukkit.getOnlinePlayers().stream()
                    .filter(player -> visible(context.getSource().getSender(), player))
                    .map(Player::getName)
                    .filter(name -> name.toLowerCase(Locale.ROOT).startsWith(builder.getRemainingLowerCase()))
                    .forEach(builder::suggest);
                return builder.buildFuture();
            })
            .executes(context -> {
                CommandSender sender = context.getSource().getSender();
                Player player = Bukkit.getPlayerExact(StringArgumentType.getString(context, "player"));
                if (player == null || !visible(sender, player)) {
                    messages.send(sender, "player-offline");
                } else {
                    action.accept(sender, player);
                }
                return Command.SINGLE_SUCCESS;
            });
    }

    private static boolean visible(CommandSender sender, Player player) {
        return !(sender instanceof Player viewer) || viewer.canSee(player);
    }
}
