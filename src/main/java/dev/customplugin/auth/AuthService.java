package dev.customplugin.auth;

import com.destroystokyo.paper.profile.PlayerProfile;
import dev.customplugin.CustomPlugin;
import dev.customplugin.Messages;
import dev.customplugin.auth.Accounts.Account;
import dev.customplugin.lobby.Worlds;
import dev.customplugin.staff.Vanish;
import io.papermc.paper.event.player.AsyncPlayerSpawnLocationEvent;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Decides who is logged in. Bedrock and premium players arrive verified and go to the lobby. Everyone else
 * waits in the limbo until /login or /register succeeds.
 */
public final class AuthService implements Listener {

    private static final int MAX_PASSWORD_LENGTH = 64;

    private final CustomPlugin plugin;
    private final Messages messages;
    private final Worlds worlds;
    private final Accounts accounts;
    private final Vanish vanish;
    private final PremiumGate gate;
    private final boolean passwordsNeeded = !Bukkit.getOnlineMode();

    /** Players that Mojang or floodgate verified during the connection now being set up. */
    private final Set<UUID> verified = ConcurrentHashMap.newKeySet();
    private final Set<UUID> authenticated = ConcurrentHashMap.newKeySet();
    /** /premium requests waiting for the player to reconnect. */
    private final Map<String, PremiumRequest> premiumRequests = new ConcurrentHashMap<>();
    /** Requests that the current connection of each name is confirming with Mojang. */
    private final Map<String, PremiumRequest> confirmingPremium = new ConcurrentHashMap<>();
    private final Map<InetAddress, Failures> failures = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> attempts = new ConcurrentHashMap<>();
    private final Set<UUID> checking = ConcurrentHashMap.newKeySet();
    /** Bounds the CPU that a flood of password checks can take. */
    private final Semaphore hashing = new Semaphore(2);

    /**
     * {@code registered} tells whether the name had an account when asked. If that changed before the player
     * came back, somebody else took the name and the request is void.
     */
    private record PremiumRequest(InetAddress address, Instant expires, boolean registered) {

        boolean validFor(InetAddress from, Account account) {
            return address.equals(from) && expires.isAfter(Instant.now()) && registered == (account != null);
        }
    }

    private record Failures(int count, Instant last) {
    }

    public AuthService(CustomPlugin plugin, Worlds worlds, Accounts accounts, Vanish vanish) {
        this.plugin = plugin;
        messages = plugin.messages();
        this.worlds = worlds;
        this.accounts = accounts;
        this.vanish = vanish;
        gate = new PremiumGate(this::mustVerifyWithMojang, plugin.getSLF4JLogger());
    }

    public void enable() {
        // Only possible after a plugin reload, when nobody's login state is known.
        Bukkit.getOnlinePlayers().forEach(player -> player.kick(messages.get("kick.plugin-reloaded")));
        if (passwordsNeeded) {
            gate.install();
        }
    }

    public void disable() {
        gate.uninstall();
    }

    public boolean isAuthenticated(Player player) {
        return authenticated.contains(player.getUniqueId());
    }

    // --- Connecting -----------------------------------------------------------------------------------------

    private boolean mustVerifyWithMojang(String name, InetAddress address) {
        Account account = accounts.find(name);
        if (account != null && account.premium() != null) {
            return true;
        }
        // One try per request: if it fails, the next connection goes to the limbo again.
        PremiumRequest request = premiumRequests.remove(Accounts.id(name));
        if (request == null || !request.validFor(address, account)) {
            confirmingPremium.remove(Accounts.id(name));
            return false;
        }
        confirmingPremium.put(Accounts.id(name), request);
        return true;
    }

    /** Runs first so that every other plugin sees the final player id. */
    @EventHandler(priority = EventPriority.LOWEST)
    void onPreLogin(AsyncPlayerPreLoginEvent event) {
        if (!passwordsNeeded || Bedrock.isVerified(event.getUniqueId())) {
            verified.add(event.getUniqueId());
            return;
        }
        String name = event.getName();
        UUID offlineId = UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
        verified.remove(offlineId);
        Component rejection = event.getUniqueId().equals(offlineId)
            ? checkOffline(event, name) : checkPremium(event, name, offlineId);
        if (rejection != null) {
            event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, rejection);
        }
    }

    private Component checkOffline(AsyncPlayerPreLoginEvent event, String name) {
        Account account = accounts.find(name);
        if (account != null && !account.name().equals(name)) {
            return messages.get("kick.name-case", Placeholder.unparsed("name", account.name()));
        }
        if (account != null && account.premium() != null && (gate.isActive() || account.hash() == null)) {
            return messages.get("kick.premium-unverified");
        }
        if (blocked(event.getAddress())) {
            return messages.get("kick.address-blocked");
        }
        // The server kicks the older connection, so without this anyone could throw a player out by name.
        Player online = Bukkit.getPlayerExact(name);
        if (online != null && !event.getAddress().equals(address(online))) {
            return messages.get("kick.already-online");
        }
        return null;
    }

    /** The server is in offline mode, so any other id was issued by the Mojang login that the gate started. */
    private Component checkPremium(AsyncPlayerPreLoginEvent event, String name, UUID offlineId) {
        Account account = accounts.find(name);
        UUID mojangId = event.getUniqueId();
        if (account != null && !account.name().equals(name)) {
            return messages.get("kick.name-case", Placeholder.unparsed("name", account.name()));
        }
        if (account != null && account.premium() != null) {
            if (!account.premium().equals(mojangId)) {
                return messages.get("kick.premium-other-owner");
            }
        } else {
            PremiumRequest request = confirmingPremium.remove(Accounts.id(name));
            if (request == null || !request.validFor(event.getAddress(), account)) {
                return messages.get("kick.premium-unverified");
            }
            if (account != null) {
                accounts.setPremium(name, mojangId);
            } else if (!accounts.createPremium(name, mojangId)) {
                return messages.get("kick.premium-name-taken");
            }
        }
        // The offline id owns the player's inventory, rank and location, so it must not change.
        PlayerProfile profile = Bukkit.createProfileExact(offlineId, name);
        profile.setProperties(event.getPlayerProfile().getProperties());
        event.setPlayerProfile(profile);
        verified.add(offlineId);
        return null;
    }

    /** Runs late to win over Multiverse's own join destination. */
    @EventHandler(priority = EventPriority.HIGHEST)
    void onSpawnLocation(AsyncPlayerSpawnLocationEvent event) {
        UUID id = event.getConnection().getProfile().getId();
        event.setSpawnLocation(verified.contains(id) ? worlds.lobbySpawn() : worlds.limboSpawn());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (verified.remove(player.getUniqueId())) {
            authenticated.add(player.getUniqueId());
        }
        refreshVisibility(player);
        if (isAuthenticated(player)) {
            return;
        }
        prompt(player);
        long timeout = Math.max(10, setting("timeout-seconds")) * 20L;
        player.getScheduler().runDelayed(plugin, task -> {
            if (!isAuthenticated(player)) {
                player.kick(messages.get("kick.timeout"));
            }
        }, null, timeout);
    }

    /** Players in the limbo neither see nor are seen. Vanished players are hidden from those who cannot vanish. */
    public void refreshVisibility(Player player) {
        for (Player other : Bukkit.getOnlinePlayers()) {
            if (other != player) {
                showOrHide(player, other);
                showOrHide(other, player);
            }
        }
    }

    private void showOrHide(Player viewer, Player player) {
        if (isAuthenticated(viewer) && isAuthenticated(player) && !vanish.hides(player, viewer)) {
            viewer.showPlayer(plugin, player);
        } else {
            viewer.hidePlayer(plugin, player);
        }
    }

    /** Tells a player in the limbo what to do next. */
    void prompt(Player player) {
        if (accounts.find(player.getName()) != null) {
            messages.send(player, "auth.ask-login");
            return;
        }
        messages.send(player, "auth.ask-register");
        if (gate.isActive()) {
            messages.send(player, "auth.ask-premium");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        authenticated.remove(id);
        attempts.remove(id);
    }

    // --- Commands -------------------------------------------------------------------------------------------

    /** Creates an account, or adds a password to a premium account that has none. */
    void register(Player player, String input) {
        String name = player.getName();
        String[] parts = input.split("\\s+");
        int minimum = setting("min-password-length");
        Account account = accounts.find(name);
        boolean addsPassword = isAuthenticated(player) && account != null && account.hash() == null;
        if (isAuthenticated(player) && !addsPassword) {
            messages.send(player, "auth.already-logged-in");
        } else if (account != null && !addsPassword) {
            messages.send(player, "auth.already-registered");
        } else if (parts.length != 2) {
            messages.send(player, "auth.write-it-twice");
        } else if (!parts[0].equals(parts[1])) {
            messages.send(player, "auth.passwords-differ");
        } else if (parts[0].length() < minimum || parts[0].length() > MAX_PASSWORD_LENGTH) {
            messages.send(player, "auth.password-length", number("min", minimum), number("max", MAX_PASSWORD_LENGTH));
        } else if (addsPassword) {
            check(player, () -> {
                accounts.setPassword(name, Passwords.hash(parts[0]));
                return true;
            }, () -> messages.send(player, "auth.password-added"),
                () -> { });
        } else {
            check(player, () -> accounts.create(name, Passwords.hash(parts[0])), () -> enterLobby(player),
                () -> messages.send(player, "auth.already-registered"));
        }
    }

    void login(Player player, String password) {
        Account account = accounts.find(player.getName());
        if (isAuthenticated(player)) {
            messages.send(player, "auth.already-logged-in");
        } else if (account == null || account.hash() == null) {
            messages.send(player, "auth.no-password-yet");
        } else if (password.length() > MAX_PASSWORD_LENGTH) {
            onWrongPassword(player);
        } else {
            check(player, () -> Passwords.matches(password, account.hash()), () -> enterLobby(player),
                () -> onWrongPassword(player));
        }
    }

    /** Runs slow password work off the main thread, one check at a time per player. */
    private void check(Player player, Supplier<Boolean> work, Runnable onSuccess, Runnable onFailure) {
        UUID id = player.getUniqueId();
        if (!checking.add(id)) {
            return;
        }
        Bukkit.getAsyncScheduler().runNow(plugin, async -> {
            boolean passed;
            hashing.acquireUninterruptibly();
            try {
                passed = work.get();
            } finally {
                hashing.release();
                checking.remove(id);
            }
            // Never runs if the player left, so a result cannot reach someone who took over the name.
            player.getScheduler().run(plugin, task -> {
                if (passed) {
                    onSuccess.run();
                } else {
                    onFailure.run();
                }
            }, null);
        });
    }

    private void onWrongPassword(Player player) {
        InetAddress address = address(player);
        failures.values().removeIf(this::expired);
        failures.merge(address, new Failures(1, Instant.now()), (old, one) -> new Failures(old.count() + 1, one.last()));
        if (attempts.merge(player.getUniqueId(), 1, Integer::sum) >= setting("attempts-per-connection")
            || blocked(address)) {
            player.kick(messages.get("kick.too-many-attempts"));
        } else {
            messages.send(player, "auth.wrong-password");
        }
    }

    private boolean blocked(InetAddress address) {
        Failures record = failures.get(address);
        return record != null && !expired(record) && record.count() >= setting("attempts-per-address");
    }

    private boolean expired(Failures record) {
        return record.last().plus(Duration.ofMinutes(setting("address-block-minutes"))).isBefore(Instant.now());
    }

    private void enterLobby(Player player) {
        authenticated.add(player.getUniqueId());
        refreshVisibility(player);
        messages.send(player, "auth.logged-in");
        player.teleportAsync(worlds.lobbySpawn());
    }

    /** Works in the limbo only for free names. Taken ones must log in first, so nobody can claim them. */
    void enablePremium(Player player) {
        Account account = accounts.find(player.getName());
        if (account == null && isAuthenticated(player)) {
            messages.send(player, "premium.java-only");
        } else if (account != null && !isAuthenticated(player)) {
            messages.send(player, "premium.login-first");
        } else if (account != null && account.premium() != null) {
            messages.send(player, "premium.already-on");
        } else if (!gate.isActive()) {
            messages.send(player, "premium.unavailable");
        } else {
            int minutes = setting("premium-confirm-minutes");
            premiumRequests.values().removeIf(request -> request.expires().isBefore(Instant.now()));
            premiumRequests.put(Accounts.id(player.getName()),
                new PremiumRequest(address(player), Instant.now().plus(Duration.ofMinutes(minutes)),
                    account != null));
            player.kick(messages.get("kick.premium-confirm", number("minutes", minutes)));
        }
    }

    void disablePremium(Player player) {
        Account account = accounts.find(player.getName());
        if (!isAuthenticated(player) || account == null || account.premium() == null) {
            messages.send(player, "premium.not-on");
        } else if (account.hash() == null) {
            messages.send(player, "premium.password-first");
        } else {
            accounts.setPremium(player.getName(), null);
            messages.send(player, "premium.off");
        }
    }

    private static InetAddress address(Player player) {
        return player.getAddress().getAddress();
    }

    /** A number from the auth section. Zero or less would lock everyone out. */
    private int setting(String name) {
        return Math.max(1, plugin.getConfig().getInt("auth." + name));
    }

    private static TagResolver number(String tag, int value) {
        return Placeholder.unparsed(tag, String.valueOf(value));
    }
}
