package dev.customplugin.lobby;

import dev.customplugin.CustomPlugin;
import dev.customplugin.Text;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/** The game mode menu described in config.yml. */
public final class GameMenu implements Listener {

    private final CustomPlugin plugin;
    private final SurvivalReturn survival;

    public GameMenu(CustomPlugin plugin, SurvivalReturn survival) {
        this.plugin = plugin;
        this.survival = survival;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    private static final class View implements InventoryHolder {

        private final Map<Integer, Consumer<Player>> clicks = new HashMap<>();
        private final Inventory inventory;

        private View(String title, int rows) {
            inventory = Bukkit.createInventory(this, Math.clamp(rows, 1, 6) * 9, Text.of(title));
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    public void open(Player player) {
        View view = new View(plugin.getConfig().getString("menu.title"), plugin.getConfig().getInt("menu.rows"));
        Material filler = Material.matchMaterial(plugin.getConfig().getString("menu.filler"));
        for (int slot = 0; filler != null && filler.isItem() && slot < view.inventory.getSize(); slot++) {
            view.inventory.setItem(slot, icon(filler, " ", List.of()));
        }
        ConfigurationSection items = plugin.getConfig().getConfigurationSection("menu.items");
        for (String name : items == null ? List.<String>of() : items.getKeys(false)) {
            ConfigurationSection item = items.getConfigurationSection(name);
            int slot = item == null ? -1 : item.getInt("slot", -1);
            Material material = item == null ? null : Material.matchMaterial(item.getString("material", ""));
            if (slot < 0 || slot >= view.inventory.getSize() || material == null || !material.isItem()) {
                plugin.getSLF4JLogger().warn("Menu item '{}' needs a valid slot and material", name);
                continue;
            }
            view.inventory.setItem(slot, icon(material, item.getString("name", name), item.getStringList("lore")));
            view.clicks.put(slot, action(item));
        }
        player.openInventory(view.inventory);
    }

    private Consumer<Player> action(ConfigurationSection item) {
        if (item.getString("destination", "").equals("survival")) {
            return player -> {
                player.closeInventory();
                survival.send(player);
            };
        }
        String message = item.getString("message", "");
        return player -> {
            if (!message.isEmpty()) {
                player.sendMessage(Text.of(message));
            }
        };
    }

    static ItemStack icon(Material material, String name, List<String> lore) {
        ItemStack item = ItemStack.of(material);
        item.editMeta(meta -> {
            meta.displayName(Text.item(name));
            meta.lore(lore.stream().map(Text::item).toList());
        });
        return item;
    }

    @EventHandler
    void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder(false) instanceof View view)) {
            return;
        }
        event.setCancelled(true);
        Consumer<Player> click = view.clicks.get(event.getRawSlot());
        if (click != null && event.getWhoClicked() instanceof Player player) {
            // Inventories must not be closed from inside a click event.
            player.getScheduler().run(plugin, task -> click.accept(player), null);
        }
    }

    @EventHandler
    void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder(false) instanceof View) {
            event.setCancelled(true);
        }
    }
}
