package dev.customplugin.auth;

import com.destroystokyo.paper.profile.PlayerProfile;
import dev.customplugin.CustomPlugin;
import dev.customplugin.Text;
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

    private static final int ATTEMPTS_PER_CONNECTION = 3;
    private static final int FAILURES_PER_ADDRESS = 12;
    private static final Duration ADDRESS_BLOCK = Duration.ofMinutes(5);
    private static final Duration PREMIUM_WINDOW = Duration.ofMinutes(5);
    private static final int MAX_PASSWORD_LENGTH = 64;

    private final CustomPlugin plugin;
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

        boolean expired() {
            return last.plus(ADDRESS_BLOCK).isBefore(Instant.now());
        }
    }

    public AuthService(CustomPlugin plugin, Worlds worlds, Accounts accounts, Vanish vanish) {
        this.plugin = plugin;
        this.worlds = worlds;
        this.accounts = accounts;
        this.vanish = vanish;
        gate = new PremiumGate(this::mustVerifyWithMojang, plugin.getSLF4JLogger());
    }

    public void enable() {
        // Only possible after a plugin reload, when nobody's login state is known.
        Bukkit.getOnlinePlayers().forEach(player -> player.kick(Text.of("<yellow>Vuelve a entrar.")));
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
        String rejection = event.getUniqueId().equals(offlineId)
            ? checkOffline(event, name) : checkPremium(event, name, offlineId);
        if (rejection != null) {
            event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, Text.of("<red>" + rejection));
        }
    }

    private String checkOffline(AsyncPlayerPreLoginEvent event, String name) {
        Account account = accounts.find(name);
        if (account != null && !account.name().equals(name)) {
            return "Ese nombre está registrado como " + account.name() + ".";
        }
        if (account != null && account.premium() != null && (gate.isActive() || account.hash() == null)) {
            return "No se pudo verificar tu cuenta premium.";
        }
        if (blocked(event.getAddress())) {
            return "Demasiados intentos fallidos. Espera unos minutos.";
        }
        // The server kicks the older connection, so without this anyone could throw a player out by name.
        Player online = Bukkit.getPlayerExact(name);
        if (online != null && !event.getAddress().equals(address(online))) {
            return "Ese jugador ya está conectado.";
        }
        return null;
    }

    /** The server is in offline mode, so any other id was issued by the Mojang login that the gate started. */
    private String checkPremium(AsyncPlayerPreLoginEvent event, String name, UUID offlineId) {
        Account account = accounts.find(name);
        UUID mojangId = event.getUniqueId();
        if (account != null && !account.name().equals(name)) {
            return "Ese nombre está registrado como " + account.name() + ".";
        }
        if (account != null && account.premium() != null) {
            if (!account.premium().equals(mojangId)) {
                return "Este nombre pertenece a otra cuenta premium.";
            }
        } else {
            PremiumRequest request = confirmingPremium.remove(Accounts.id(name));
            if (request == null || !request.validFor(event.getAddress(), account)) {
                return "No se pudo verificar tu cuenta premium.";
            }
            if (account != null) {
                accounts.setPremium(name, mojangId);
            } else if (!accounts.createPremium(name, mojangId)) {
                return "Alguien acaba de registrar ese nombre.";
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
        long timeout = Math.max(10, plugin.getConfig().getInt("auth.timeout-seconds", 60)) * 20L;
        player.getScheduler().runDelayed(plugin, task -> {
            if (!isAuthenticated(player)) {
                player.kick(Text.of("<red>Se acabó el tiempo para iniciar sesión."));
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
            player.sendMessage(Text.of("<yellow>Inicia sesión con <white>/login \\<contraseña>"));
            return;
        }
        player.sendMessage(Text.of("<yellow>Regístrate con <white>/register \\<contraseña> \\<contraseña>"));
        if (gate.isActive()) {
            player.sendMessage(Text.of("<yellow>¿Compraste Minecraft? Usa <click:run_command:'/premium'>"
                + "<white>/premium</click> y entra sin contraseña"));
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
        int minimum = plugin.getConfig().getInt("auth.min-password-length", 6);
        Account account = accounts.find(name);
        boolean addsPassword = isAuthenticated(player) && account != null && account.hash() == null;
        if (isAuthenticated(player) && !addsPassword) {
            fail(player, "Ya iniciaste sesión.");
        } else if (account != null && !addsPassword) {
            fail(player, "Ya tienes cuenta. Usa /login.");
        } else if (parts.length != 2) {
            fail(player, "Escribe la contraseña dos veces, sin espacios.");
        } else if (!parts[0].equals(parts[1])) {
            fail(player, "Las contraseñas no coinciden.");
        } else if (parts[0].length() < minimum || parts[0].length() > MAX_PASSWORD_LENGTH) {
            fail(player, "La contraseña debe tener entre " + minimum + " y " + MAX_PASSWORD_LENGTH + " caracteres.");
        } else if (addsPassword) {
            check(player, () -> {
                accounts.setPassword(name, Passwords.hash(parts[0]));
                return true;
            }, () -> player.sendMessage(Text.of("<green>Contraseña guardada. Seguirás entrando como premium.")),
                () -> { });
        } else {
            check(player, () -> accounts.create(name, Passwords.hash(parts[0])), () -> enterLobby(player),
                () -> fail(player, "Ya tienes cuenta. Usa /login."));
        }
    }

    void login(Player player, String password) {
        Account account = accounts.find(player.getName());
        if (isAuthenticated(player)) {
            fail(player, "Ya iniciaste sesión.");
        } else if (account == null || account.hash() == null) {
            fail(player, "Aún no tienes contraseña. Usa /register.");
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
        failures.values().removeIf(Failures::expired);
        failures.merge(address, new Failures(1, Instant.now()), (old, one) -> new Failures(old.count() + 1, one.last()));
        if (attempts.merge(player.getUniqueId(), 1, Integer::sum) >= ATTEMPTS_PER_CONNECTION || blocked(address)) {
            player.kick(Text.of("<red>Demasiados intentos fallidos."));
        } else {
            fail(player, "Contraseña incorrecta.");
        }
    }

    private boolean blocked(InetAddress address) {
        Failures record = failures.get(address);
        return record != null && !record.expired() && record.count() >= FAILURES_PER_ADDRESS;
    }

    private void enterLobby(Player player) {
        authenticated.add(player.getUniqueId());
        refreshVisibility(player);
        player.sendMessage(Text.of("<green>Sesión iniciada."));
        player.teleportAsync(worlds.lobbySpawn());
    }

    /** Works in the limbo only for free names. Taken ones must log in first, so nobody can claim them. */
    void enablePremium(Player player) {
        Account account = accounts.find(player.getName());
        if (account == null && isAuthenticated(player)) {
            fail(player, "Esto es solo para cuentas de Java.");
        } else if (account != null && !isAuthenticated(player)) {
            fail(player, "Primero inicia sesión con /login y luego usa /premium.");
        } else if (account != null && account.premium() != null) {
            fail(player, "Ya entras como premium. Para volver a la contraseña usa /premium off.");
        } else if (!gate.isActive()) {
            fail(player, "La entrada premium no está disponible ahora.");
        } else {
            premiumRequests.values().removeIf(request -> request.expires().isBefore(Instant.now()));
            premiumRequests.put(Accounts.id(player.getName()),
                new PremiumRequest(address(player), Instant.now().plus(PREMIUM_WINDOW), account != null));
            player.kick(Text.of("<green>Vuelve a entrar para confirmar tu cuenta premium."
                + "<newline><gray>Tienes 5 minutos. Si no es premium, esa entrada fallará"
                + "<newline>y luego podrás entrar con contraseña."));
        }
    }

    void disablePremium(Player player) {
        Account account = accounts.find(player.getName());
        if (!isAuthenticated(player) || account == null || account.premium() == null) {
            fail(player, "No tienes activada la entrada premium.");
        } else if (account.hash() == null) {
            fail(player, "Primero crea una contraseña con /register, o no podrías volver a entrar.");
        } else {
            accounts.setPremium(player.getName(), null);
            player.sendMessage(Text.of("<yellow>Entrada premium desactivada. La próxima vez usa tu contraseña."));
        }
    }

    private static InetAddress address(Player player) {
        return player.getAddress().getAddress();
    }

    private static void fail(Player player, String message) {
        player.sendMessage(Text.of("<red>" + message));
    }
}
