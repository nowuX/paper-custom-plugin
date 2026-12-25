package dev.customplugin.display;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.model.group.Group;
import org.bukkit.entity.Player;

final class LuckPermsRanks implements Ranks {

    private final LuckPerms luckPerms = LuckPermsProvider.get();

    @Override
    public Component prefix(Player player) {
        String prefix = luckPerms.getPlayerAdapter(Player.class).getMetaData(player).getPrefix();
        if (prefix == null || prefix.isBlank()) {
            return Component.empty();
        }
        // The outer component keeps the prefix colour from spreading to the name.
        return Component.text().append(LegacyComponentSerializer.legacyAmpersand().deserialize(prefix.stripTrailing()))
            .append(Component.space()).build();
    }

    @Override
    public String group(Player player) {
        return luckPerms.getPlayerAdapter(Player.class).getUser(player).getPrimaryGroup();
    }

    @Override
    public int weight(Player player) {
        Group group = luckPerms.getGroupManager().getGroup(group(player));
        return group == null ? 0 : Math.max(0, group.getWeight().orElse(0));
    }
}
