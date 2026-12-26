package dev.customplugin.lobby;

import dev.customplugin.CustomPlugin;
import java.nio.file.Files;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Random;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.GameMode;
import org.bukkit.GameRules;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.WorldCreator;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.generator.WorldInfo;

/** Finds the limbo, lobby and survival worlds named in config.yml. */
public final class Worlds {

    /** The two groups of worlds. Each has its own rules and inventories. */
    static final String LOBBY = "lobby";
    static final String SURVIVAL = "survival";

    private static final int PLATFORM_Y = 64;

    private final CustomPlugin plugin;
    private final String limbo;
    private final String lobby;
    private final List<String> survival;

    public Worlds(CustomPlugin plugin) {
        this.plugin = plugin;
        limbo = plugin.getConfig().getString("worlds.limbo");
        lobby = plugin.getConfig().getString("worlds.lobby");
        survival = plugin.getConfig().getStringList("worlds.survival");
    }

    /** Uses an existing world, such as one made with Multiverse, or creates an empty one. */
    public void createLimbo() {
        if (find(limbo) != null) {
            return;
        }
        World world = WorldCreator.ofKey(new NamespacedKey(plugin, limbo))
            .generator(new VoidGenerator(Material.BARRIER, 1)).generateStructures(false).createWorld();
        Objects.requireNonNull(world, "Cannot create the limbo world");
    }

    /** Loads the lobby, which the server does not do by itself. If there is none, builds a small platform. */
    public void loadLobby() {
        if (find(lobby) != null) {
            return;
        }
        NamespacedKey key = NamespacedKey.minecraft(lobby);
        boolean exists = Files.isDirectory(Bukkit.getWorlds().getFirst().getWorldPath()
            .resolveSibling(lobby));
        World world = WorldCreator.ofKey(key).generator(newLobby()).generateStructures(false).createWorld();
        Objects.requireNonNull(world, "Cannot load the lobby world");
        if (!exists) {
            world.setTime(plugin.getConfig().getInt("worlds.new-lobby.time"));
            world.setGameRule(GameRules.ADVANCE_TIME, false);
            world.setGameRule(GameRules.ADVANCE_WEATHER, false);
        }
    }

    private VoidGenerator newLobby() {
        String name = plugin.getConfig().getString("worlds.new-lobby.material");
        Material floor = Material.matchMaterial(name);
        if (floor == null || !floor.isBlock() || floor.isAir()) {
            plugin.getSLF4JLogger().warn("'{}' is not valid for worlds.new-lobby.material, using quartz", name);
            floor = Material.QUARTZ_BLOCK;
        }
        return new VoidGenerator(floor, Math.clamp(plugin.getConfig().getInt("worlds.new-lobby.size"), 1, 16));
    }

    public void applyRules() {
        for (World world : Bukkit.getWorlds()) {
            if (isLobby(world) || isSurvival(world)) {
                world.setDifficulty(rule(world, "difficulty", Difficulty.class));
                world.setGameRule(GameRules.PVP, plugin.getConfig().getBoolean(rulePath(world, "pvp")));
            }
        }
    }

    /** Survival worlds end this many blocks away from 0 0 in each direction. */
    public void applyBorders() {
        for (String name : survival) {
            World world = find(name);
            double distance = plugin.getConfig().getDouble("worlds.borders." + name);
            if (world != null && distance > 0) {
                WorldBorder border = world.getWorldBorder();
                border.setCenter(0, 0);
                border.setSize(Math.clamp(distance * 2, 1, border.getMaxSize()));
            }
        }
    }

    public GameMode gameMode(World world) {
        return rule(world, "game-mode", GameMode.class);
    }

    /** Falls back to the config.yml inside the jar, so files written by older versions keep working. */
    private <T extends Enum<T>> T rule(World world, String name, Class<T> type) {
        String path = rulePath(world, name);
        String value = plugin.getConfig().getString(path);
        try {
            return Enum.valueOf(type, value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            String standard = plugin.getConfig().getDefaults().getString(path);
            plugin.getSLF4JLogger().warn("'{}' is not valid for {}, using {}", value, path, standard);
            return Enum.valueOf(type, standard.toUpperCase(Locale.ROOT));
        }
    }

    private String rulePath(World world, String name) {
        return "worlds.rules." + group(world) + "." + name;
    }

    /** The limbo, and any world not listed as survival, counts as lobby so nobody carries survival items there. */
    String group(World world) {
        return isSurvival(world) ? SURVIVAL : LOBBY;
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

    /** Empty except for a square floor, at most one chunk wide. */
    private static final class VoidGenerator extends ChunkGenerator {

        private final Material floor;
        private final int size;

        private VoidGenerator(Material floor, int size) {
            this.floor = floor;
            this.size = size;
        }

        @Override
        public void generateSurface(WorldInfo info, Random random, int chunkX, int chunkZ, ChunkData chunk) {
            if (chunkX == 0 && chunkZ == 0) {
                chunk.setRegion(0, PLATFORM_Y, 0, size, PLATFORM_Y + 1, size, floor);
            }
        }

        @Override
        public Location getFixedSpawnLocation(World world, Random random) {
            return new Location(world, size / 2.0, PLATFORM_Y + 1, size / 2.0);
        }
    }
}
