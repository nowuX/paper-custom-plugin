package dev.customplugin.lobby;

import dev.customplugin.CustomPlugin;
import dev.customplugin.auth.AuthService;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;

/** The compass that opens the menu. It exists only in the lobby and cannot be moved or dropped. */
public final class LobbyCompass implements Listener {

    /** Long enough for inventory plugins to finish swapping items after a world change. */
    private static final int DELAY_TICKS = 2;

    private final CustomPlugin plugin;
    private final Worlds worlds;
    private final AuthService auth;
    private final GameMenu menu;
    private final NamespacedKey key;

    public LobbyCompass(CustomPlugin plugin, Worlds worlds, AuthService auth, GameMenu menu) {
        this.plugin = plugin;
        this.worlds = worlds;
        this.auth = auth;
        this.menu = menu;
        key = new NamespacedKey(plugin, "lobby_compass");
    }

    private void refresh(Player player) {
        player.getScheduler().runDelayed(plugin, task -> {
            PlayerInventory inventory = player.getInventory();
            for (int slot = 0; slot < inventory.getSize(); slot++) {
                if (isCompass(inventory.getItem(slot))) {
                    inventory.setItem(slot, null);
                }
            }
            if (worlds.isLobby(player.getWorld()) && auth.isAuthenticated(player)) {
                give(inventory);
            }
        }, null, DELAY_TICKS);
    }

    private void give(PlayerInventory inventory) {
        int slot = Math.clamp(plugin.getConfig().getInt("compass.slot"), 0, 8);
        ItemStack compass = GameMenu.icon(material(), plugin.getConfig().getString("compass.name"),
            plugin.getConfig().getStringList("compass.lore"));
        compass.editPersistentDataContainer(data -> data.set(key, PersistentDataType.BOOLEAN, true));
        ItemStack occupant = inventory.getItem(slot);
        // A compass already there is the one that Skript used to hand out.
        boolean keep = occupant != null && !occupant.isEmpty() && occupant.getType() != Material.COMPASS;
        if (keep && inventory.firstEmpty() < 0) {
            return;
        }
        inventory.setItem(slot, compass);
        if (keep) {
            inventory.addItem(occupant);
        }
    }

    private Material material() {
        String name = plugin.getConfig().getString("compass.material");
        Material material = Material.matchMaterial(name);
        if (material == null || !material.isItem() || material.isAir()) {
            plugin.getSLF4JLogger().warn("'{}' is not valid for compass.material, using a compass", name);
            return Material.COMPASS;
        }
        return material;
    }

    private boolean isCompass(ItemStack item) {
        return item != null && !item.isEmpty() && item.getPersistentDataContainer().has(key);
    }

    @EventHandler
    void onJoin(PlayerJoinEvent event) {
        refresh(event.getPlayer());
    }

    @EventHandler
    void onWorldChange(PlayerChangedWorldEvent event) {
        refresh(event.getPlayer());
    }

    @EventHandler
    void onRespawn(PlayerRespawnEvent event) {
        refresh(event.getPlayer());
    }

    @EventHandler
    void onDeath(PlayerDeathEvent event) {
        event.getDrops().removeIf(this::isCompass);
    }

    /** Protection plugins cancel clicks in the lobby, so cancelled events count too. */
    @EventHandler(priority = EventPriority.HIGH)
    void onInteract(PlayerInteractEvent event) {
        if (event.getAction().isRightClick() && event.getAction() != Action.PHYSICAL && isCompass(event.getItem())
            && auth.isAuthenticated(event.getPlayer())) {
            event.setCancelled(true);
            menu.open(event.getPlayer());
        }
    }

    @EventHandler(ignoreCancelled = true)
    void onDrop(PlayerDropItemEvent event) {
        event.setCancelled(isCompass(event.getItemDrop().getItemStack()));
    }

    @EventHandler(ignoreCancelled = true)
    void onSwap(PlayerSwapHandItemsEvent event) {
        event.setCancelled(isCompass(event.getMainHandItem()) || isCompass(event.getOffHandItem()));
    }

    @EventHandler(ignoreCancelled = true)
    void onClick(InventoryClickEvent event) {
        PlayerInventory inventory = event.getWhoClicked().getInventory();
        boolean hotbarKey = event.getHotbarButton() >= 0 && isCompass(inventory.getItem(event.getHotbarButton()));
        boolean offhandKey = event.getClick() == ClickType.SWAP_OFFHAND && isCompass(inventory.getItemInOffHand());
        if (isCompass(event.getCurrentItem()) || isCompass(event.getCursor()) || hotbarKey || offhandKey) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    void onDrag(InventoryDragEvent event) {
        event.setCancelled(isCompass(event.getOldCursor()));
    }
}
