package dev.customplugin.display;

import dev.customplugin.CustomPlugin;
import dev.customplugin.Text;
import dev.customplugin.auth.AuthService;
import dev.customplugin.lobby.Worlds;
import dev.customplugin.staff.Vanish;
import io.papermc.paper.scoreboard.numbers.NumberFormat;
import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Score;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

/** The player list: header, footer, ranks, ping, and health while in survival. Ranks also appear above each player's head. */
public final class TabList implements Listener {

    private static final int UPDATE_TICKS = 20;
    /** Faster than the rest, so damage shows at once. */
    private static final int STATUS_TICKS = 5;

    private final CustomPlugin plugin;
    private final AuthService auth;
    private final Worlds worlds;
    private final Ranks ranks;
    private final Vanish vanish;
    /** Shared by everyone and never saved, unlike the main scoreboard. */
    private final Scoreboard scoreboard = Bukkit.getScoreboardManager().getNewScoreboard();
    /** The text at the right of each name. */
    private final Objective status;

    public TabList(CustomPlugin plugin, AuthService auth, Worlds worlds, Ranks ranks, Vanish vanish) {
        this.plugin = plugin;
        this.auth = auth;
        this.worlds = worlds;
        this.ranks = ranks;
        this.vanish = vanish;
        status = scoreboard.registerNewObjective("ping", Criteria.DUMMY, Component.text("Ping"));
        status.setDisplaySlot(DisplaySlot.PLAYER_LIST);
        Bukkit.getScheduler().runTaskTimer(plugin, this::update, UPDATE_TICKS, UPDATE_TICKS);
        Bukkit.getScheduler().runTaskTimer(plugin,
            () -> Bukkit.getOnlinePlayers().stream().filter(auth::isAuthenticated).forEach(this::updateStatus),
            STATUS_TICKS, STATUS_TICKS);
    }

    @EventHandler
    void onJoin(PlayerJoinEvent event) {
        event.getPlayer().setScoreboard(scoreboard);
        update();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    void onQuit(PlayerQuitEvent event) {
        String name = event.getPlayer().getName();
        scoreboard.resetScores(name);
        Team team = scoreboard.getTeam(name);
        if (team != null) {
            team.unregister();
        }
    }

    private void update() {
        // Players in the limbo and vanished ones are hidden from the list, so they do not count either.
        List<? extends Player> listed = Bukkit.getOnlinePlayers().stream().filter(auth::isAuthenticated).toList();
        List<? extends Player> online = listed.stream().filter(player -> !vanish.isVanished(player)).toList();
        List<String> staffGroups = plugin.getConfig().getStringList("tab-list.staff-groups");
        long staff = online.stream().filter(player -> staffGroups.contains(ranks.group(player))).count();
        LocalDateTime now = LocalDateTime.now();
        TagResolver shared = TagResolver.resolver(
            Placeholder.unparsed("online", String.valueOf(online.size())),
            Placeholder.unparsed("staff", String.valueOf(staff)),
            Placeholder.unparsed("time", format("tab-list.time-format", now)),
            Placeholder.unparsed("date", format("tab-list.date-format", now)));
        String header = lines("tab-list.header");
        String footer = lines("tab-list.footer");
        for (Player player : Bukkit.getOnlinePlayers()) {
            TagResolver tags = TagResolver.resolver(shared, Placeholder.unparsed("player", player.getName()),
                Placeholder.unparsed("ping", String.valueOf(player.getPing())));
            player.sendPlayerListHeaderAndFooter(Text.of(header, tags), Text.of(footer, tags));
        }
        // Those who can vanish still see each other, so everyone keeps an entry.
        updateEntries(listed);
    }

    /** A wrong pattern is shown as written, which reveals the mistake. */
    private String format(String path, LocalDateTime time) {
        String pattern = plugin.getConfig().getString(path);
        try {
            return DateTimeFormatter.ofPattern(pattern).format(time);
        } catch (IllegalArgumentException | DateTimeException exception) {
            return pattern;
        }
    }

    private String lines(String path) {
        return String.join("<reset><newline>", plugin.getConfig().getStringList(path));
    }

    private void updateEntries(Collection<? extends Player> players) {
        for (Player player : players) {
            Component prefix = ranks.prefix(player);
            Team team = scoreboard.getTeam(player.getName());
            if (team == null) {
                team = scoreboard.registerNewTeam(player.getName());
                team.addEntry(player.getName());
            }
            if (!team.prefix().equals(prefix)) {
                // The client uses the team prefix both in the list and above the head.
                team.prefix(prefix);
            }
            int weight = ranks.weight(player);
            if (player.getPlayerListOrder() != weight) {
                player.setPlayerListOrder(weight);
            }
            updateStatus(player);
        }
    }

    private void updateStatus(Player player) {
        String group = worlds.isSurvival(player.getWorld()) ? "survival" : "lobby";
        // Rounded up like the client does, so only a dead player shows 0.
        int health = (int) Math.ceil(player.getHealth());
        NumberFormat format = NumberFormat.fixed(Text.of(plugin.getConfig().getString("tab-list.beside-name." + group),
            Placeholder.unparsed("health", String.valueOf(health)),
            Placeholder.unparsed("ping", String.valueOf(player.getPing()))));
        Score score = status.getScore(player.getName());
        if (!score.isScoreSet() || !format.equals(score.numberFormat())) {
            score.setScore(player.getPing());
            score.numberFormat(format);
        }
    }
}
