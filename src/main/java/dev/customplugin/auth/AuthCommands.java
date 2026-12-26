package dev.customplugin.auth;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import dev.customplugin.Messages;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import org.bukkit.entity.Player;

/** /register, /login and /premium. */
public final class AuthCommands {

    private AuthCommands() {
    }

    public static void register(Commands commands, AuthService auth, Messages messages) {
        commands.register(password("register", auth::register), messages.raw("commands.register"), List.of("reg"));
        commands.register(password("login", auth::login), messages.raw("commands.login"), List.of("l"));
        commands.register(Commands.literal("premium")
            .requires(source -> source.getSender() instanceof Player)
            .executes(context -> run(context, auth::enablePremium))
            .then(Commands.literal("off").executes(context -> run(context, auth::disablePremium)))
            .build(), messages.raw("commands.premium"));
    }

    /** Takes the raw rest of the line, because a single word would not allow symbols in passwords. */
    private static LiteralCommandNode<CommandSourceStack> password(String name, BiConsumer<Player, String> action) {
        return Commands.literal(name)
            .requires(source -> source.getSender() instanceof Player)
            .then(Commands.argument("password", StringArgumentType.greedyString())
                .executes(context -> run(context, player ->
                    action.accept(player, StringArgumentType.getString(context, "password").strip()))))
            .build();
    }

    private static int run(CommandContext<CommandSourceStack> context, Consumer<Player> action) {
        action.accept((Player) context.getSource().getSender());
        return Command.SINGLE_SUCCESS;
    }
}
