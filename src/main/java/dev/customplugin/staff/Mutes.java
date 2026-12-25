package dev.customplugin.staff;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.customplugin.CustomPlugin;
import dev.customplugin.Text;
import dev.customplugin.command.PlayerCommands;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.persistence.PersistentDataType;

/** /mute and /unmute. The end of the mute is kept in the player's save file, so leaving does not lift it. */
public final class Mutes implements Listener {

    private static final long FOREVER = Long.MAX_VALUE;
    private static final Pattern DURATION = Pattern.compile("([1-9]\\d{0,3})([mhd])");
    /** Vanilla commands that show text to other players. */
    private static final Set<String> TALKING = Set.of("msg", "tell", "w", "me", "teammsg", "tm", "say");

    private final NamespacedKey key;
    /** End of each online player's mute, in milliseconds. Read from the chat threads. */
    private final Map<UUID, Long> muted = new ConcurrentHashMap<>();

    public Mutes(CustomPlugin plugin) {
        key = new NamespacedKey(plugin, "muted_until");
    }

    public void register(Commands commands) {
        commands.register(Commands.literal("mute")
            .requires(source -> source.getSender().hasPermission("customplugin.mute"))
            .then(PlayerCommands.target((sender, player) -> mute(sender, player, FOREVER))
                .then(Commands.argument("time", StringArgumentType.word())
                    .suggests((context, builder) -> builder.suggest("10m").suggest("2h").suggest("1d").buildFuture())
                    .executes(context -> {
                        CommandSender sender = context.getSource().getSender();
                        Player player = Bukkit.getPlayerExact(StringArgumentType.getString(context, "player"));
                        Duration time = parse(StringArgumentType.getString(context, "time"));
                        if (player == null) {
                            sender.sendMessage(Text.of("<red>Ese jugador no está conectado."));
                        } else if (time == null) {
                            sender.sendMessage(Text.of("<red>Escribe el tiempo como 10m, 2h o 1d."));
                        } else {
                            mute(sender, player, System.currentTimeMillis() + time.toMillis());
                        }
                        return Command.SINGLE_SUCCESS;
                    }))).build(), "Impide que un jugador hable");
        commands.register(Commands.literal("unmute")
            .requires(source -> source.getSender().hasPermission("customplugin.mute"))
            .then(PlayerCommands.target(this::unmute)).build(), "Permite que un jugador vuelva a hablar");
    }

    /** Null when the text is not a number followed by m, h or d. */
    static Duration parse(String text) {
        Matcher matcher = DURATION.matcher(text);
        if (!matcher.matches()) {
            return null;
        }
        long amount = Long.parseLong(matcher.group(1));
        return switch (matcher.group(2)) {
            case "m" -> Duration.ofMinutes(amount);
            case "h" -> Duration.ofHours(amount);
            default -> Duration.ofDays(amount);
        };
    }

    private void mute(CommandSender sender, Player player, long until) {
        player.getPersistentDataContainer().set(key, PersistentDataType.LONG, until);
        muted.put(player.getUniqueId(), until);
        sender.sendMessage(Text.of("<green>Silenciaste a <white><player></white><time>.",
            Placeholder.unparsed("player", player.getName()), Placeholder.unparsed("time", remaining(until))));
        explain(player, until);
    }

    private void unmute(CommandSender sender, Player player) {
        if (activeMute(player) == null) {
            sender.sendMessage(Text.of("<red>Ese jugador no está silenciado."));
            return;
        }
        player.getPersistentDataContainer().remove(key);
        muted.remove(player.getUniqueId());
        sender.sendMessage(Text.of("<green><white><player></white> ya puede hablar.",
            Placeholder.unparsed("player", player.getName())));
        player.sendMessage(Text.of("<green>Ya puedes hablar."));
    }

    private Long activeMute(Player player) {
        Long until = muted.get(player.getUniqueId());
        return until != null && until > System.currentTimeMillis() ? until : null;
    }

    private static void explain(Player player, long until) {
        player.sendMessage(Text.of("<red>Estás silenciado" + remaining(until) + "."));
    }

    private static String remaining(long until) {
        if (until == FOREVER) {
            return "";
        }
        long minutes = Math.ceilDiv(until - System.currentTimeMillis(), 60_000L);
        if (minutes < 60) {
            return " por " + minutes + " min";
        }
        long hours = Math.ceilDiv(minutes, 60L);
        return hours < 48 ? " por " + hours + " h" : " por " + Math.ceilDiv(hours, 24L) + " días";
    }

    private void block(Player player, Cancellable event) {
        Long until = activeMute(player);
        if (until != null) {
            event.setCancelled(true);
            explain(player, until);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onChat(AsyncChatEvent event) {
        block(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onCommand(PlayerCommandPreprocessEvent event) {
        String label = event.getMessage().substring(1).split(" ", 2)[0].toLowerCase(Locale.ROOT);
        if (TALKING.contains(label.substring(label.indexOf(':') + 1))) {
            block(event.getPlayer(), event);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onJoin(PlayerJoinEvent event) {
        Long until = event.getPlayer().getPersistentDataContainer().get(key, PersistentDataType.LONG);
        if (until != null) {
            muted.put(event.getPlayer().getUniqueId(), until);
        }
    }

    @EventHandler
    void onQuit(PlayerQuitEvent event) {
        muted.remove(event.getPlayer().getUniqueId());
    }
}
