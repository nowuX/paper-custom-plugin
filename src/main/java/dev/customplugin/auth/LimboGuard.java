package dev.customplugin.auth;

import dev.customplugin.Messages;
import dev.customplugin.lobby.Worlds;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.util.Locale;
import java.util.Set;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

/** Blocks everything except logging in until the player is authenticated. */
public final class LimboGuard implements Listener {

    private static final Set<String> ALLOWED_COMMANDS = Set.of("login", "l", "register", "reg", "premium");

    private final AuthService auth;
    private final Worlds worlds;
    private final Messages messages;

    public LimboGuard(AuthService auth, Worlds worlds, Messages messages) {
        this.auth = auth;
        this.worlds = worlds;
        this.messages = messages;
    }

    private void block(Entity entity, Cancellable event) {
        if (entity instanceof Player player && !auth.isAuthenticated(player)) {
            event.setCancelled(true);
        }
    }

    private void blockAndExplain(Player player, Cancellable event) {
        block(player, event);
        if (!auth.isAuthenticated(player)) {
            messages.send(player, "auth.not-yet");
            auth.prompt(player);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onCommand(PlayerCommandPreprocessEvent event) {
        String label = event.getMessage().substring(1).split(" ", 2)[0].toLowerCase(Locale.ROOT);
        if (!ALLOWED_COMMANDS.contains(label.replace("customplugin:", ""))) {
            blockAndExplain(event.getPlayer(), event);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onChat(AsyncChatEvent event) {
        blockAndExplain(event.getPlayer(), event);
        event.viewers().removeIf(viewer -> viewer instanceof Player player && !auth.isAuthenticated(player));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onMove(PlayerMoveEvent event) {
        if (event.hasChangedPosition()) {
            block(event.getPlayer(), event);
        }
    }

    /** Other plugins may try to send the player elsewhere on join. */
    @EventHandler(priority = EventPriority.LOWEST)
    void onTeleport(PlayerTeleportEvent event) {
        if (!event.getTo().getWorld().equals(worlds.limbo())) {
            block(event.getPlayer(), event);
        }
    }

    /** A player who left while dead respawns after joining. */
    @EventHandler(priority = EventPriority.HIGHEST)
    void onRespawn(PlayerRespawnEvent event) {
        if (!auth.isAuthenticated(event.getPlayer())) {
            event.setRespawnLocation(worlds.limboSpawn());
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onDamage(EntityDamageEvent event) {
        block(event.getEntity(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onAttack(EntityDamageByEntityEvent event) {
        block(event.getDamager(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onHunger(FoodLevelChangeEvent event) {
        block(event.getEntity(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onPickup(EntityPickupItemEvent event) {
        block(event.getEntity(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onDrop(PlayerDropItemEvent event) {
        block(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onInteract(PlayerInteractEvent event) {
        block(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onInteractEntity(PlayerInteractEntityEvent event) {
        block(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onSwapHands(PlayerSwapHandItemsEvent event) {
        block(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onClick(InventoryClickEvent event) {
        block(event.getWhoClicked(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onDrag(InventoryDragEvent event) {
        block(event.getWhoClicked(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onBreak(BlockBreakEvent event) {
        block(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onPlace(BlockPlaceEvent event) {
        block(event.getPlayer(), event);
    }
}
