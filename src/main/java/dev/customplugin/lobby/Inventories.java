package dev.customplugin.lobby;

import com.destroystokyo.paper.event.player.PlayerPostRespawnEvent;
import dev.customplugin.CustomPlugin;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;

/**
 * Keeps separate items, experience, health, hunger and effects for the lobby and survival.
 *
 * <p>The set that is not in use is stored inside the player's own save file. Both sets are therefore written
 * together, and a crash can neither duplicate nor lose items.
 */
public final class Inventories implements Listener {

    private final CustomPlugin plugin;
    private final Worlds worlds;
    /** Which set the player is carrying now. */
    private final NamespacedKey activeKey;

    public Inventories(CustomPlugin plugin, Worlds worlds) {
        this.plugin = plugin;
        this.worlds = worlds;
        activeKey = key("active_inventory");
    }

    /** Everything that changes hands, already decoded so that applying it cannot fail halfway. */
    private record Contents(ItemStack[] items, ItemStack[] enderChest, int level, float progress, double health,
                            double absorption, int food, float saturation, float exhaustion,
                            Collection<PotionEffect> effects) {

        static final Contents EMPTY =
            new Contents(new ItemStack[0], new ItemStack[0], 0, 0, 20, 0, 20, 5, 0, List.of());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onJoin(PlayerJoinEvent event) {
        update(event.getPlayer());
        applyGameMode(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onWorldChange(PlayerChangedWorldEvent event) {
        update(event.getPlayer());
    }

    /** Covers players who joined dead, whose items are only settled once they respawn. */
    @EventHandler(priority = EventPriority.LOWEST)
    void onRespawn(PlayerPostRespawnEvent event) {
        update(event.getPlayer());
    }

    private void update(Player player) {
        if (player.isDead()) {
            return;
        }
        PersistentDataContainer data = player.getPersistentDataContainer();
        String wanted = worlds.group(player.getWorld());
        // Before this plugin managed inventories, a player's save file held their survival items.
        String active = data.getOrDefault(activeKey, PersistentDataType.STRING, Worlds.SURVIVAL);
        if (wanted.equals(active)) {
            return;
        }
        // Decoded first: if it is damaged, this throws and the player keeps what they carry.
        Contents next = read(data.get(storageKey(wanted), PersistentDataType.TAG_CONTAINER));
        Contents current = capture(player);
        data.set(storageKey(active), PersistentDataType.TAG_CONTAINER, write(current, data));
        data.set(activeKey, PersistentDataType.STRING, wanted);
        data.remove(storageKey(wanted));
        apply(player, next);
        applyGameMode(player);
    }

    private void applyGameMode(Player player) {
        player.setGameMode(worlds.gameMode(player.getWorld()));
    }

    private static Contents capture(Player player) {
        if (player.getOpenInventory().getTopInventory() instanceof CraftingInventory grid
            && grid.getHolder() == player) {
            List<ItemStack> loose = new ArrayList<>(Arrays.asList(grid.getMatrix()));
            grid.setMatrix(new ItemStack[grid.getMatrix().length]);
            loose.add(player.getItemOnCursor());
            player.setItemOnCursor(null);
            return capture(player, loose);
        }
        player.closeInventory();
        return capture(player, List.of());
    }

    /** Loose items go after the last slot, and are handed back when these contents return. */
    private static Contents capture(Player player, List<ItemStack> loose) {
        List<ItemStack> items = new ArrayList<>(Arrays.asList(player.getInventory().getContents()));
        loose.stream().filter(item -> item != null && !item.isEmpty()).forEach(items::add);
        return new Contents(items.toArray(ItemStack[]::new), player.getEnderChest().getContents(), player.getLevel(),
            player.getExp(), player.getHealth(), player.getAbsorptionAmount(), player.getFoodLevel(),
            player.getSaturation(), player.getExhaustion(), player.getActivePotionEffects());
    }

    private static void apply(Player player, Contents contents) {
        fill(player, player.getInventory(), contents.items());
        fill(player, player.getEnderChest(), contents.enderChest());
        player.setLevel(contents.level());
        player.setExp(contents.progress());
        player.clearActivePotionEffects();
        player.addPotionEffects(contents.effects());
        player.setAbsorptionAmount(contents.absorption());
        player.setHealth(Math.clamp(contents.health(), 1, player.getAttribute(Attribute.MAX_HEALTH).getValue()));
        player.setFoodLevel(contents.food());
        player.setSaturation(contents.saturation());
        player.setExhaustion(contents.exhaustion());
        player.setFireTicks(0);
        player.setFallDistance(0);
        player.setRemainingAir(player.getMaximumAir());
    }

    private static void fill(Player player, Inventory inventory, ItemStack[] items) {
        int size = inventory.getSize();
        inventory.setContents(Arrays.copyOf(items, size));
        if (items.length > size) {
            player.give(Arrays.copyOfRange(items, size, items.length));
        }
    }

    private PersistentDataContainer write(Contents contents, PersistentDataContainer parent) {
        PersistentDataContainer data = parent.getAdapterContext().newPersistentDataContainer();
        data.set(key("items"), PersistentDataType.BYTE_ARRAY, ItemStack.serializeItemsAsBytes(contents.items()));
        data.set(key("ender_chest"), PersistentDataType.BYTE_ARRAY,
            ItemStack.serializeItemsAsBytes(contents.enderChest()));
        data.set(key("level"), PersistentDataType.INTEGER, contents.level());
        data.set(key("progress"), PersistentDataType.FLOAT, contents.progress());
        data.set(key("health"), PersistentDataType.DOUBLE, contents.health());
        data.set(key("absorption"), PersistentDataType.DOUBLE, contents.absorption());
        data.set(key("food"), PersistentDataType.INTEGER, contents.food());
        data.set(key("saturation"), PersistentDataType.FLOAT, contents.saturation());
        data.set(key("exhaustion"), PersistentDataType.FLOAT, contents.exhaustion());
        YamlConfiguration effects = new YamlConfiguration();
        effects.set("effects", List.copyOf(contents.effects()));
        data.set(key("effects"), PersistentDataType.STRING, effects.saveToString());
        return data;
    }

    private Contents read(PersistentDataContainer data) {
        if (data == null) {
            return Contents.EMPTY;
        }
        YamlConfiguration effects = new YamlConfiguration();
        try {
            effects.loadFromString(data.get(key("effects"), PersistentDataType.STRING));
        } catch (InvalidConfigurationException exception) {
            throw new IllegalStateException("Damaged potion effects", exception);
        }
        return new Contents(
            ItemStack.deserializeItemsFromBytes(data.get(key("items"), PersistentDataType.BYTE_ARRAY)),
            ItemStack.deserializeItemsFromBytes(data.get(key("ender_chest"), PersistentDataType.BYTE_ARRAY)),
            data.get(key("level"), PersistentDataType.INTEGER),
            data.get(key("progress"), PersistentDataType.FLOAT),
            data.get(key("health"), PersistentDataType.DOUBLE),
            data.get(key("absorption"), PersistentDataType.DOUBLE),
            data.get(key("food"), PersistentDataType.INTEGER),
            data.get(key("saturation"), PersistentDataType.FLOAT),
            data.get(key("exhaustion"), PersistentDataType.FLOAT),
            effects.getList("effects", List.of()).stream().map(PotionEffect.class::cast).toList());
    }

    private NamespacedKey storageKey(String group) {
        return key("inventory_" + group);
    }

    private NamespacedKey key(String name) {
        return new NamespacedKey(plugin, name);
    }
}
