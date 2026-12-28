package dev.munchysmp.core;

import org.bukkit.Bukkit;
import org.bukkit.GameRule;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.WorldType;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Keeps the original Survival world as Spawn and creates a fresh Survival world
 * for random teleport. Existing world folders are never deleted or renamed.
 */
public final class WorldManager implements Listener {
    private static final int WORLD_LAYOUT_VERSION = 2;

    private final World survivalWorld;
    private final World spawnWorld;
    private final World ffaWorld;

    public WorldManager(JavaPlugin plugin) {
        int savedLayout = plugin.getConfig().getInt("worlds.layout-version", 0);
        String configuredSurvival = plugin.getConfig().getString("worlds.survival");
        String configuredSpawn = plugin.getConfig().getString("worlds.spawn");

        World firstExistingOverworld = Bukkit.getWorlds().stream()
                .filter(world -> world.getEnvironment() == World.Environment.NORMAL)
                .findFirst().orElse(null);

        String spawnName;
        String survivalName;

        if (savedLayout < WORLD_LAYOUT_VERSION) {
            // Migrate the previously designated Survival world into the Spawn role.
            // A new, separate "survival" world is generated for /rtp and normal play.
            spawnName = configuredSurvival;
            if (spawnName == null || spawnName.isBlank()) {
                spawnName = firstExistingOverworld == null ? "world" : firstExistingOverworld.getName();
            }
            survivalName = "survival";
            if (survivalName.equalsIgnoreCase(spawnName)) {
                survivalName = "survival_new";
            }
        } else {
            spawnName = configuredSpawn == null || configuredSpawn.isBlank() ? "world" : configuredSpawn;
            survivalName = configuredSurvival == null || configuredSurvival.isBlank() ? "survival" : configuredSurvival;
        }

        this.spawnWorld = loadOrCreate(spawnName);
        this.survivalWorld = loadOrCreate(survivalName);
        this.ffaWorld = loadOrCreate(plugin.getConfig().getString("worlds.ffa", "ffa"));

        for (World world : new World[]{survivalWorld, spawnWorld, ffaWorld}) {
            if (world != null) world.setGameRule(GameRule.LOCATOR_BAR, false);
        }

        plugin.getConfig().set("worlds.layout-version", WORLD_LAYOUT_VERSION);
        plugin.getConfig().set("worlds.survival", survivalWorld.getName());
        plugin.getConfig().set("worlds.spawn", spawnWorld.getName());
        plugin.getConfig().set("worlds.ffa", ffaWorld.getName());
        plugin.saveConfig();
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    private World loadOrCreate(String name) {
        World world = Bukkit.getWorld(name);
        if (world != null) return world;
        WorldCreator creator = new WorldCreator(name);
        creator.environment(World.Environment.NORMAL);
        creator.type(WorldType.NORMAL);
        return Bukkit.createWorld(creator);
    }

    public World survivalWorld() { return survivalWorld; }
    public World spawnWorld() { return spawnWorld; }
    public World ffaWorld() { return ffaWorld; }
    public boolean isSurvival(World world) { return world != null && survivalWorld.getUID().equals(world.getUID()); }
    public boolean isSpawn(World world) { return world != null && spawnWorld.getUID().equals(world.getUID()); }

    @EventHandler
    public void onFirstJoin(PlayerJoinEvent event) {
        if (!event.getPlayer().hasPlayedBefore()) {
            event.getPlayer().teleportAsync(spawnWorld.getSpawnLocation());
        }
    }
}
