package dev.customplugin.lobby;

import dev.customplugin.CustomPlugin;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.generator.WorldInfo;

/** Finds the limbo, lobby and survival worlds named in config.yml. */
public final class Worlds {

    private static final int PLATFORM_Y = 64;

    private final CustomPlugin plugin;
    private final String limbo;
    private final String lobby;
    private final List<String> survival;

    public Worlds(CustomPlugin plugin) {
        this.plugin = plugin;
        limbo = plugin.getConfig().getString("worlds.limbo", "limbo");
        lobby = plugin.getConfig().getString("worlds.lobby", "lobby");
        survival = plugin.getConfig().getStringList("worlds.survival");
    }

    /** Uses an existing world, such as one made with Multiverse, or creates an empty one. */
    public void createLimbo() {
        if (find(limbo) != null) {
            return;
        }
        World world = WorldCreator.ofKey(new NamespacedKey(plugin, limbo))
            .generator(new VoidGenerator()).generateStructures(false).createWorld();
        Objects.requireNonNull(world, "Cannot create the limbo world");
    }

    public World limbo() {
        return Objects.requireNonNull(find(limbo), "The limbo world was unloaded");
    }

    public Location limboSpawn() {
        World world = limbo();
        return world.getGenerator() instanceof VoidGenerator
            ? new Location(world, 0.5, PLATFORM_Y + 1, 0.5) : world.getSpawnLocation();
    }

    public Location lobbySpawn() {
        World world = find(lobby);
        if (world == null) {
            plugin.getSLF4JLogger().warn("World '{}' is not loaded, using the main world as lobby", lobby);
            world = Bukkit.getWorlds().getFirst();
        }
        return world.getSpawnLocation();
    }

    public Location survivalSpawn() {
        World world = survival.isEmpty() ? null : find(survival.getFirst());
        return (world == null ? Bukkit.getWorlds().getFirst() : world).getSpawnLocation().toCenterLocation();
    }

    public boolean isLobby(World world) {
        return named(world, lobby);
    }

    public boolean isSurvival(World world) {
        return survival.stream().anyMatch(name -> named(world, name));
    }

    private static World find(String name) {
        return Bukkit.getWorlds().stream().filter(world -> named(world, name)).findFirst().orElse(null);
    }

    private static boolean named(World world, String name) {
        return world.getKey().value().equals(name) || world.getName().equals(name);
    }

    /** Empty except for one invisible block to stand on. */
    private static final class VoidGenerator extends ChunkGenerator {

        @Override
        public void generateSurface(WorldInfo info, Random random, int chunkX, int chunkZ, ChunkData chunk) {
            if (chunkX == 0 && chunkZ == 0) {
                chunk.setBlock(0, PLATFORM_Y, 0, Material.BARRIER);
            }
        }

        @Override
        public Location getFixedSpawnLocation(World world, Random random) {
            return new Location(world, 0.5, PLATFORM_Y + 1, 0.5);
        }
    }
}
