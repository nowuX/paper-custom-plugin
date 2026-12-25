package dev.customplugin.staff;

import dev.customplugin.Text;
import dev.customplugin.auth.AuthService;
import dev.customplugin.command.PlayerCommands;
import io.papermc.paper.command.brigadier.Commands;
import java.util.List;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;

/** /fly, /vanish and /invsee. */
public final class StaffCommands implements Listener {

    private final AuthService auth;
    private final Vanish vanish;

    public StaffCommands(AuthService auth, Vanish vanish) {
        this.auth = auth;
        this.vanish = vanish;
    }

    public void register(Commands commands) {
        commands.register(PlayerCommands.simple("fly", StaffCommands::toggleFlight)
            .requires(source -> source.getSender() instanceof Player player && player.hasPermission("customplugin.fly"))
            .build(), "Activa o desactiva el vuelo");
        commands.register(PlayerCommands.simple("vanish", this::toggleVanish)
            .requires(source -> source.getSender() instanceof Player player
                && player.hasPermission(Vanish.PERMISSION))
            .build(), "Te hace invisible para los demás");
        commands.register(PlayerCommands.literal("invsee")
            .requires(source -> source.getSender() instanceof Player player
                && player.hasPermission("customplugin.invsee"))
            .then(PlayerCommands.target(StaffCommands::openInventory)).build(), "Abre el inventario de un jugador");
    }

    private static void toggleFlight(Player player) {
        boolean now = !player.getAllowFlight();
        player.setAllowFlight(now);
        player.sendMessage(Text.of(now ? "<green>Vuelo activado." : "<yellow>Vuelo desactivado."));
    }

    private void toggleVanish(Player player) {
        vanish.toggle(player);
        auth.refreshVisibility(player);
    }

    /** Opens the real inventory, not a copy, so items cannot be duplicated. It has no room for the armor. */
    private static void openInventory(CommandSender sender, Player target) {
        Player viewer = (Player) sender;
        if (viewer.equals(target)) {
            viewer.sendMessage(Text.of("<red>Ese es tu propio inventario."));
            return;
        }
        List<Component> worn = Stream.concat(Stream.of(target.getInventory().getArmorContents()),
                Stream.of(target.getInventory().getItemInOffHand()))
            .filter(item -> item != null && !item.isEmpty()).map(ItemStack::displayName).toList();
        if (!worn.isEmpty()) {
            viewer.sendMessage(Text.of("<gray>Lleva puesto: ")
                .append(Component.join(JoinConfiguration.separator(Component.space()), worn)));
        }
        viewer.openInventory(target.getInventory());
    }

    /** What is taken after the player's data was saved would exist twice. */
    @EventHandler
    void onQuit(PlayerQuitEvent event) {
        List.copyOf(event.getPlayer().getInventory().getViewers()).stream()
            .filter(viewer -> !viewer.equals(event.getPlayer())).forEach(HumanEntity::closeInventory);
    }
}
