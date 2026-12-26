package dev.customplugin.staff;

import dev.customplugin.Messages;
import dev.customplugin.auth.AuthService;
import dev.customplugin.command.PlayerCommands;
import io.papermc.paper.command.brigadier.Commands;
import java.util.List;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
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
    private final Messages messages;

    public StaffCommands(AuthService auth, Vanish vanish, Messages messages) {
        this.auth = auth;
        this.vanish = vanish;
        this.messages = messages;
    }

    public void register(Commands commands) {
        commands.register(PlayerCommands.simple("fly", this::toggleFlight)
            .requires(source -> source.getSender() instanceof Player player && player.hasPermission("customplugin.fly"))
            .build(), messages.raw("commands.fly"));
        commands.register(PlayerCommands.simple("vanish", this::toggleVanish)
            .requires(source -> source.getSender() instanceof Player player
                && player.hasPermission(Vanish.PERMISSION))
            .build(), messages.raw("commands.vanish"));
        commands.register(PlayerCommands.literal("invsee")
            .requires(source -> source.getSender() instanceof Player player
                && player.hasPermission("customplugin.invsee"))
            .then(PlayerCommands.target(messages, this::openInventory)).build(),
            messages.raw("commands.invsee"));
    }

    private void toggleFlight(Player player) {
        boolean now = !player.getAllowFlight();
        player.setAllowFlight(now);
        messages.send(player, now ? "fly.on" : "fly.off");
    }

    private void toggleVanish(Player player) {
        vanish.toggle(player);
        auth.refreshVisibility(player);
    }

    /** Opens the real inventory, not a copy, so items cannot be duplicated. It has no room for the armor. */
    private void openInventory(CommandSender sender, Player target) {
        Player viewer = (Player) sender;
        if (viewer.equals(target)) {
            messages.send(viewer, "invsee.yourself");
            return;
        }
        List<Component> worn = Stream.concat(Stream.of(target.getInventory().getArmorContents()),
                Stream.of(target.getInventory().getItemInOffHand()))
            .filter(item -> item != null && !item.isEmpty()).map(ItemStack::displayName).toList();
        if (!worn.isEmpty()) {
            messages.send(viewer, "invsee.wearing", Placeholder.component("items",
                Component.join(JoinConfiguration.separator(Component.space()), worn)));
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
