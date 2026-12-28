package dev.munchysmp.core;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

public final class FfaManager implements CommandExecutor, Listener {
    private static final int SIZE = 100;
    private static final int HALF = SIZE / 2;
    private static final int CLEAR_HEIGHT = 52;
    private static final int WALL_HEIGHT = 50;
    private static final int MAX_PLAYER_HEIGHT = 50;
    private static final long RESET_TICKS = 5L * 60L * 20L;

    private final JavaPlugin plugin;
    private final File dataFile;
    private final YamlConfiguration data;
    private final Set<UUID> fighters = new HashSet<>();
    private final Map<UUID, Location> returnLocations = new HashMap<>();
    private final Map<UUID, Location> pendingSetups = new HashMap<>();
    private final Map<String, BlockData> changedBlocks = new HashMap<>();
    private final Random random = new Random();

    private World arenaWorld;
    private int minX, maxX, minZ, maxZ, floorY;
    private boolean configured;
    private boolean generating;
    private boolean resetting;
    private BukkitTask resetTask;
    private BukkitTask saveTask;

    public FfaManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.dataFile = new File(plugin.getDataFolder(), "ffa.yml");
        this.data = YamlConfiguration.loadConfiguration(dataFile);
        loadArena();
        loadChanges();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        if (configured) {
            restorePendingChanges();
            startTasks();
        }
    }

    private boolean isStaff(CommandSender sender) {
        return sender.isOp() || sender.hasPermission("munchysmp.owner") || sender.hasPermission("munchysmp.dev");
    }

    private void send(CommandSender sender, String message) {
        sender.sendMessage("§8[§6MunchySMP§8] §r" + message);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            send(sender, "§cThis command must be used in-game.");
            return true;
        }

        if (args.length == 0) {
            if (!configured) {
                send(player, "§cThe FFA arena has not been set up yet.");
                send(player, "§7An Owner or Dev must run §e/ffa setup§7 at the chosen arena centre.");
                return true;
            }
            join(player);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("leave")) {
            leave(player, true);
            return true;
        }

        if (sub.equals("delete")) {
            if (!isStaff(player)) {
                send(player, "§cOnly Owner and Dev can delete the FFA arena.");
                return true;
            }
            if (!configured || arenaWorld == null) {
                send(player, "§cThere is no configured FFA arena to delete.");
                return true;
            }
            if (generating || resetting) {
                send(player, "§cWait until arena generation or repair has finished.");
                return true;
            }
            if (args.length < 2 || !args[1].equalsIgnoreCase("confirm")) {
                send(player, "§cWARNING: This permanently clears a 300×300 area around the FFA arena, from bedrock to the top of the world.");
                send(player, "§eEverything inside that 300×300 area will be removed. The FFA world itself and everything outside it will be kept.");
                send(player, "§eRun §f/ffa delete confirm §eto continue.");
                return true;
            }
            deleteArena(player);
            return true;
        }

        if (sub.equals("setup")) {
            if (!isStaff(player)) {
                send(player, "§cOnly Owner and Dev can set up the FFA arena.");
                return true;
            }
            if (args.length == 1) {
                World dedicatedWorld = plugin instanceof MunchySMP munchy ? munchy.worlds().ffaWorld() : player.getWorld();
                if (!player.getWorld().equals(dedicatedWorld)) {
                    pendingSetups.remove(player.getUniqueId());
                    send(player, "§cYou are not in the dedicated FFA world.");
                    send(player, "§eGo to the FFA world yourself, stand at the exact centre you want, then run §f/ffa setup§e.");
                    send(player, "§7This command will not teleport you or use the old arena location.");
                    return true;
                }
                Location centre = player.getLocation().clone();
                pendingSetups.put(player.getUniqueId(), centre);
                send(player, "§aNew FFA centre selected at your current location.");
                send(player, "§7The arena will be 100×100 and centred on where you are standing.");
                send(player, "§eStay within 5 blocks and run §f/ffa setup confirm§e to build it.");
                return true;
            }
            if (!args[1].equalsIgnoreCase("confirm")) {
                send(player, "§cUsage: /ffa setup [confirm]");
                return true;
            }
            Location centre = pendingSetups.remove(player.getUniqueId());
            if (centre == null || centre.getWorld() == null || !centre.getWorld().equals(player.getWorld())
                    || centre.distanceSquared(player.getLocation()) > 25.0) {
                send(player, "§cRun /ffa setup again at the chosen centre, then confirm within 5 blocks.");
                return true;
            }
            if (generating || resetting) {
                send(player, "§cThe arena is already being generated or repaired.");
                return true;
            }
            beginSetup(player, centre);
            return true;
        }

        if (sub.equals("reset")) {
            if (!isStaff(player)) {
                send(player, "§cOnly Owner and Dev can force an arena reset.");
                return true;
            }
            if (!configured) send(player, "§cThe arena has not been set up.");
            else if (resetting) send(player, "§eThe arena is already resetting.");
            else {
                send(player, "§eStarting an FFA arena repair...");
                resetArena();
            }
            return true;
        }

        if (sub.equals("info")) {
            if (!configured) send(player, "§cThe FFA arena has not been set up.");
            else send(player, "§aArena: §f100×100 §7| §aHeight limit: §f50 blocks §7| §aWorld: §f" + arenaWorld.getName()
                    + " §7| §aRepair: §fevery 5 minutes");
            return true;
        }

        send(player, "§eFFA commands: §f/ffa §7(join), §f/ffa leave §7(leave), §f/ffa info");
        if (isStaff(player)) send(player, "§eStaff: §f/ffa setup §7(create), §f/ffa reset §7(repair), §f/ffa delete confirm §7(delete)");
        return true;
    }

    private void deleteArena(Player requester) {
        final World world = arenaWorld;
        // Reset a full 300×300 square centred on the previous 100×100 arena.
        final int centreX = (minX + maxX) / 2;
        final int centreZ = (minZ + maxZ) / 2;
        final int clearMinX = centreX - 150;
        final int clearMaxX = clearMinX + 299;
        final int clearMinZ = centreZ - 150;
        final int clearMaxZ = clearMinZ + 299;
        final int bottom = world.getMinHeight();
        final int top = world.getMaxHeight() - 1;
        generating = true;
        configured = false;
        if (resetTask != null) { resetTask.cancel(); resetTask = null; }
        if (saveTask != null) { saveTask.cancel(); saveTask = null; }

        for (UUID id : new HashSet<>(fighters)) {
            Player fighter = Bukkit.getPlayer(id);
            if (fighter != null) {
                Location exit = plugin instanceof MunchySMP munchy
                        ? munchy.worlds().spawnWorld().getSpawnLocation()
                        : world.getSpawnLocation();
                fighter.teleport(exit);
                send(fighter, "§eThe FFA arena is being deleted by staff.");
            }
        }
        fighters.clear();
        returnLocations.clear();
        pendingSetups.clear();
        changedBlocks.clear();
        data.set("arena.enabled", false);
        data.set("arena.world", null);
        data.set("arena.min-x", null);
        data.set("arena.max-x", null);
        data.set("arena.min-z", null);
        data.set("arena.max-z", null);
        data.set("arena.floor-y", null);
        data.set("changes", null);
        saveData();
        send(requester, "§eDeleting the FFA arena. Please wait for the completion message before running /ffa setup.");

        // Clear every block in the complete 300×300 reset square.
        final long width = clearMaxX - clearMinX + 1L;
        final long depth = clearMaxZ - clearMinZ + 1L;
        final long height = top - bottom + 1L;
        final long total = width * depth * height;
        final long[] cursor = {0L};
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            int processed = 0;
            while (cursor[0] < total && processed < 2500) {
                long index = cursor[0]++;
                int x = clearMinX + (int) (index % width);
                int z = clearMinZ + (int) ((index / width) % depth);
                int y = bottom + (int) (index / (width * depth));
                Block block = world.getBlockAt(x, y, z);
                // Clear all blocks in the 300×300 reset area, including any old walls and barriers.
                block.setType(Material.AIR, false);
                processed++;
            }
            if (cursor[0] >= total) {
                task.cancel();
                arenaWorld = null;
                configured = false;
                generating = false;
                resetting = false;
                minX = maxX = minZ = maxZ = floorY = 0;
                saveData();
                send(requester, "§aFFA arena deleted. The FFA world has been kept; use /ffa setup to create a new arena.");
            }
        }, 1L, 1L);
    }

    private void beginSetup(Player player, Location centre) {
        generating = true;
        configured = false;
        fighters.clear();
        returnLocations.clear();
        changedBlocks.clear();
        arenaWorld = centre.getWorld();
        int centerX = centre.getBlockX();
        int centerZ = centre.getBlockZ();
        minX = centerX - HALF;
        maxX = minX + SIZE - 1;
        minZ = centerZ - HALF;
        maxZ = minZ + SIZE - 1;
        floorY = centre.getBlockY() - 1;

        if (floorY <= arenaWorld.getMinHeight() + 4 || floorY + WALL_HEIGHT + 2 >= arenaWorld.getMaxHeight()) {
            generating = false;
            send(player, "§cThere is not enough room to build the arena from bedrock to the 50-block wall. Choose a higher or lower safe area.");
            return;
        }

        data.set("arena.enabled", false);
        data.set("changes", null);
        saveData();
        send(player, "§eGenerating the 100×100 arena. This may take a little while; please stay nearby.");

        final long plane = (long) SIZE * SIZE;
        final int depth = floorY - arenaWorld.getMinHeight() + 1;
        final long total = plane * (CLEAR_HEIGHT + (long) depth);
        final long[] cursor = {0L};
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            int processed = 0;
            while (cursor[0] < total && processed < 2500) {
                long index = cursor[0]++;
                int layer = (int) (index / plane);
                long within = index % plane;
                int x = minX + (int) (within % SIZE);
                int z = minZ + (int) (within / SIZE);
                int y;
                Material material;
                if (layer < CLEAR_HEIGHT) {
                    // Clear the complete playable volume above the floor.
                    y = floorY + 1 + layer;
                    material = Material.AIR;
                } else {
                    // Build a continuous foundation from the arena floor all the way to the world's bedrock.
                    y = floorY - (layer - CLEAR_HEIGHT);
                    if (y == arenaWorld.getMinHeight()) material = Material.BEDROCK;
                    else if (y == floorY) material = Material.GRASS_BLOCK;
                    else if (y >= floorY - 3) material = Material.DIRT;
                    else if (y < 0) material = Material.DEEPSLATE;
                    else material = Material.STONE;
                }
                arenaWorld.getBlockAt(x, y, z).setType(material, false);
                processed++;
            }

            if (cursor[0] >= total) {
                task.cancel();
                buildTerrainMounds();
                buildDesignedWall();
                buildBarrierPerimeterAndRoof();
                configured = true;
                generating = false;
                saveArena();
                startTasks();
                Location spawn = new Location(arenaWorld, centre.getBlockX() + 0.5, floorY + 1.0,
                        centre.getBlockZ() + 0.5, centre.getYaw(), 0.0f);
                player.teleport(spawn);
                send(player, "§aFFA arena created! §7Use §f/ffa §7to join and §f/ffa leave §7to exit.");
                send(player, "§7The arena will automatically repair itself every 5 minutes.");
            }
        }, 1L, 1L);
    }

    private void buildTerrainMounds() {
        // Low, rounded terrain features leave the centre mostly open for Crystal PvP.
        int[][] mounds = {
                {minX + 18, minZ + 22, 7, 5},
                {minX + 76, minZ + 18, 6, 4},
                {minX + 24, minZ + 75, 8, 6},
                {minX + 75, minZ + 76, 7, 5},
                {minX + 50, minZ + 12, 5, 3},
                {minX + 12, minZ + 51, 5, 4},
                {minX + 88, minZ + 49, 6, 4},
                {minX + 52, minZ + 88, 5, 3}
        };
        for (int[] mound : mounds) {
            int cx = mound[0], cz = mound[1], radius = mound[2], height = mound[3];
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    double distance = Math.sqrt(dx * dx + dz * dz);
                    if (distance > radius) continue;
                    int rise = Math.max(1, (int) Math.ceil(height * (1.0 - distance / (radius + 0.35))));
                    for (int dy = 1; dy <= rise; dy++) {
                        Material material = dy == rise ? Material.GRASS_BLOCK
                                : (dy >= rise - 2 ? Material.DIRT : Material.STONE);
                        arenaWorld.getBlockAt(cx + dx, floorY + dy, cz + dz).setType(material, false);
                    }
                }
            }
        }
    }

    private void buildDesignedWall() {
        Material[] palette = {
                Material.POLISHED_BLACKSTONE_BRICKS, Material.BLACKSTONE, Material.OBSIDIAN,
                Material.CRYING_OBSIDIAN, Material.GILDED_BLACKSTONE
        };

        for (int t = 0; t < SIZE; t++) {
            buildWallColumn(minX + t, minZ, t, palette);
            buildWallColumn(minX + t, maxZ, t, palette);
            buildWallColumn(minX, minZ + t, t, palette);
            buildWallColumn(maxX, minZ + t, t, palette);
        }

        // Four decorated corner towers with glowing amethyst and crying-obsidian accents.
        int[][] corners = {{minX + 4, minZ + 4}, {minX + 4, maxZ - 4},
                {maxX - 4, minZ + 4}, {maxX - 4, maxZ - 4}};
        for (int[] corner : corners) {
            int cx = corner[0], cz = corner[1];
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    if (Math.abs(dx) != 3 && Math.abs(dz) != 3) continue;
                    for (int dy = 1; dy <= WALL_HEIGHT; dy++) {
                        Material material = dy % 6 == 0 ? Material.CRYING_OBSIDIAN
                                : (dy >= 16 ? Material.POLISHED_BLACKSTONE_BRICKS : Material.BLACKSTONE);
                        arenaWorld.getBlockAt(cx + dx, floorY + dy, cz + dz).setType(material, false);
                    }
                }
            }
            arenaWorld.getBlockAt(cx, floorY + WALL_HEIGHT, cz).setType(Material.AMETHYST_BLOCK, false);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (Math.abs(dx) == 1 || Math.abs(dz) == 1) {
                        arenaWorld.getBlockAt(cx + dx, floorY + WALL_HEIGHT - 1, cz + dz).setType(Material.POLISHED_BLACKSTONE_BRICKS, false);
                    }
                }
            }
        }
    }


    private void buildBarrierPerimeterAndRoof() {
        // Invisible perimeter wall sits just outside the decorative wall and continues to bedrock.
        int bottom = arenaWorld.getMinHeight();
        int top = floorY + WALL_HEIGHT;
        for (int y = bottom; y <= top; y++) {
            for (int offset = 0; offset < SIZE + 2; offset++) {
                int x = minX - 1 + offset;
                int z = minZ - 1 + offset;
                arenaWorld.getBlockAt(x, y, minZ - 1).setType(Material.BARRIER, false);
                arenaWorld.getBlockAt(x, y, maxZ + 1).setType(Material.BARRIER, false);
                arenaWorld.getBlockAt(minX - 1, y, z).setType(Material.BARRIER, false);
                arenaWorld.getBlockAt(maxX + 1, y, z).setType(Material.BARRIER, false);
            }
        }
        // A complete barrier ceiling stops players flying or ender-pearl clipping over the wall.
        int roofY = floorY + WALL_HEIGHT + 1;
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                arenaWorld.getBlockAt(x, roofY, z).setType(Material.BARRIER, false);
            }
        }
    }

    private boolean isBarrierBoundary(Location location) {
        if (location == null || location.getWorld() == null || !location.getWorld().equals(arenaWorld)) return false;
        int x = location.getBlockX(), y = location.getBlockY(), z = location.getBlockZ();
        boolean perimeter = (x == minX - 1 || x == maxX + 1) && z >= minZ - 1 && z <= maxZ + 1
                || (z == minZ - 1 || z == maxZ + 1) && x >= minX - 1 && x <= maxX + 1;
        boolean roof = y == floorY + WALL_HEIGHT + 1 && x >= minX && x <= maxX && z >= minZ && z <= maxZ;
        return (perimeter && y >= arenaWorld.getMinHeight() && y <= floorY + WALL_HEIGHT) || roof;
    }

    private void buildWallColumn(int x, int z, int t, Material[] palette) {
        for (int dy = 1; dy <= WALL_HEIGHT; dy++) {
            Material material;
            if (dy <= 2 || dy >= 13) material = Material.POLISHED_BLACKSTONE_BRICKS;
            else if (t % 16 == 0) material = Material.OBSIDIAN;
            else if (t % 16 == 1) material = Material.CRYING_OBSIDIAN;
            else if (t % 16 == 2) material = Material.GILDED_BLACKSTONE;
            else material = palette[(t / 3 + dy / 4) % 2];
            arenaWorld.getBlockAt(x, floorY + dy, z).setType(material, false);
            // The inner face is two blocks thick for a solid, decorative perimeter.
            if (x == minX || x == maxX) {
                arenaWorld.getBlockAt(x + (x == minX ? 1 : -1), floorY + dy, z).setType(material, false);
            } else {
                arenaWorld.getBlockAt(x, floorY + dy, z + (z == minZ ? 1 : -1)).setType(material, false);
            }
        }
        if (t % 4 != 2) {
            arenaWorld.getBlockAt(x, floorY + WALL_HEIGHT, z).setType(Material.POLISHED_BLACKSTONE_BRICKS, false);
        }
        if (t % 16 == 0) {
            arenaWorld.getBlockAt(x, floorY + WALL_HEIGHT, z).setType(Material.CRYING_OBSIDIAN, false);
            arenaWorld.getBlockAt(x, floorY + 6, z).setType(Material.GILDED_BLACKSTONE, false);
        }
    }

    private void loadArena() {
        if (!data.getBoolean("arena.enabled", false)) return;
        String worldName = data.getString("arena.world");
        arenaWorld = worldName == null ? null : Bukkit.getWorld(worldName);
        if (arenaWorld == null) {
            plugin.getLogger().warning("FFA arena world '" + worldName + "' is not loaded; FFA is disabled.");
            return;
        }
        minX = data.getInt("arena.min-x");
        maxX = data.getInt("arena.max-x");
        minZ = data.getInt("arena.min-z");
        maxZ = data.getInt("arena.max-z");
        floorY = data.getInt("arena.floor-y");
        configured = true;
    }

    private void saveArena() {
        data.set("arena.enabled", true);
        data.set("arena.world", arenaWorld.getName());
        data.set("arena.min-x", minX);
        data.set("arena.max-x", maxX);
        data.set("arena.min-z", minZ);
        data.set("arena.max-z", maxZ);
        data.set("arena.floor-y", floorY);
        saveData();
    }

    private void loadChanges() {
        ConfigurationSection section = data.getConfigurationSection("changes");
        if (section == null) return;
        for (String key : section.getKeys(false)) {
            String value = section.getString(key);
            if (value == null) continue;
            try {
                changedBlocks.put(key, Bukkit.createBlockData(value));
            } catch (IllegalArgumentException ignored) {
                plugin.getLogger().warning("Skipping invalid saved FFA block data at " + key);
            }
        }
    }

    private void restorePendingChanges() {
        if (changedBlocks.isEmpty()) return;
        plugin.getLogger().info("Restoring " + changedBlocks.size() + " saved FFA arena block changes.");
        resetArena();
    }

    private void startTasks() {
        if (resetTask != null) resetTask.cancel();
        if (saveTask != null) saveTask.cancel();
        resetTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (configured && !generating && !resetting) resetArena();
        }, RESET_TICKS, RESET_TICKS);
        saveTask = Bukkit.getScheduler().runTaskTimer(plugin, this::saveData, 600L, 600L);
    }

    private void resetArena() {
        if (!configured || resetting || arenaWorld == null) return;
        resetting = true;
        List<Map.Entry<String, BlockData>> snapshot = new ArrayList<>(changedBlocks.entrySet());
        final int[] cursor = {0};
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            int processed = 0;
            while (cursor[0] < snapshot.size() && processed < 2000) {
                Map.Entry<String, BlockData> entry = snapshot.get(cursor[0]++);
                String[] parts = entry.getKey().split(",", 3);
                if (parts.length == 3) {
                    try {
                        int x = Integer.parseInt(parts[0]);
                        int y = Integer.parseInt(parts[1]);
                        int z = Integer.parseInt(parts[2]);
                        arenaWorld.getBlockAt(x, y, z).setBlockData(entry.getValue(), false);
                    } catch (NumberFormatException ignored) { }
                }
                processed++;
            }
            if (cursor[0] >= snapshot.size()) {
                task.cancel();
                cleanArenaDrops();
                changedBlocks.clear();
                data.set("changes", null);
                saveData();
                resetting = false;
                for (UUID id : fighters) {
                    Player fighter = Bukkit.getPlayer(id);
                    if (fighter != null) fighter.sendMessage("§a[FFA] Arena repaired!");
                }
            }
        }, 1L, 1L);
    }

    private void cleanArenaDrops() {
        if (arenaWorld == null) return;
        for (Entity entity : arenaWorld.getNearbyEntities(
                new Location(arenaWorld, (minX + maxX) / 2.0, floorY + 8, (minZ + maxZ) / 2.0),
                SIZE / 2.0 + 2, 35, SIZE / 2.0 + 2)) {
            if (entity instanceof Item || entity instanceof ExperienceOrb) entity.remove();
        }
    }

    private void saveData() {
        try {
            data.set("changes", null);
            for (Map.Entry<String, BlockData> entry : changedBlocks.entrySet()) {
                data.set("changes." + entry.getKey(), entry.getValue().getAsString());
            }
            if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
            data.save(dataFile);
        } catch (IOException exception) {
            plugin.getLogger().severe("Could not save FFA arena data: " + exception.getMessage());
        }
    }

    private boolean inFootprint(Location location) {
        return configured && location != null && location.getWorld() != null
                && location.getWorld().equals(arenaWorld)
                && location.getBlockX() >= minX && location.getBlockX() <= maxX
                && location.getBlockZ() >= minZ && location.getBlockZ() <= maxZ
                && location.getBlockY() >= arenaWorld.getMinHeight() && location.getBlockY() <= floorY + MAX_PLAYER_HEIGHT + 10;
    }

    private boolean inPlayableArea(Location location) {
        return inFootprint(location)
                && location.getBlockX() > minX + 1 && location.getBlockX() < maxX - 1
                && location.getBlockZ() > minZ + 1 && location.getBlockZ() < maxZ - 1;
    }

    private boolean isWithinVolume(Block block) {
        Location location = block.getLocation();
        return inFootprint(location);
    }

    private boolean isInteriorBlock(Block block) {
        Location location = block.getLocation();
        return inPlayableArea(location) && location.getBlockY() >= floorY && location.getBlockY() <= floorY + MAX_PLAYER_HEIGHT;
    }

    private String blockKey(Block block) {
        return block.getX() + "," + block.getY() + "," + block.getZ();
    }

    private void remember(Block block, BlockData original) {
        if (!isWithinVolume(block)) return;
        changedBlocks.putIfAbsent(blockKey(block), original.clone());
    }

    private void join(Player player) {
        if (!configured || generating || resetting || arenaWorld == null) {
            send(player, "§cThe FFA arena is not ready right now.");
            return;
        }
        if (fighters.contains(player.getUniqueId())) {
            send(player, "§eYou are already in the FFA arena.");
            return;
        }
        returnLocations.put(player.getUniqueId(), player.getLocation().clone());
        fighters.add(player.getUniqueId());
        int margin = 15;
        int x = minX + margin + random.nextInt(SIZE - margin * 2);
        int z = minZ + margin + random.nextInt(SIZE - margin * 2);
        Location destination = new Location(arenaWorld, x + 0.5, floorY + 1.0, z + 0.5);
        player.setFallDistance(0);
        player.teleport(destination);
        player.setInvulnerable(false);
        send(player, "§aYou joined Crystal FFA! §7Your own gear is at risk. You can leave anytime with /ffa leave unless you're in combat.");
        send(player, "§7Use §f/ffa leave §7to leave when you are not in combat.");
    }

    private void leave(Player player, boolean message) {
        UUID id = player.getUniqueId();
        if (fighters.contains(id) && CombatManager.isInCombat(id)) {
            if (message) send(player, "§cYou cannot leave FFA while in combat! §7Wait until your combat tag expires.");
            return;
        }
        if (!fighters.remove(id)) {
            if (message) send(player, "§cYou are not in the FFA arena.");
            return;
        }
        Location destination = returnLocations.remove(id);
        if (destination == null || destination.getWorld() == null) {
            destination = player.getWorld().getSpawnLocation();
        }
        player.teleport(destination);
        if (message) send(player, "§aYou left the FFA arena.");
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFfaExitCommand(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (!fighters.contains(player.getUniqueId())) return;

        String commandLine = event.getMessage().substring(1).trim();
        if (commandLine.isEmpty()) return;
        String rootCommand = commandLine.split("\\s+", 2)[0].toLowerCase(Locale.ROOT);
        int namespaceSeparator = rootCommand.indexOf(':');
        if (namespaceSeparator >= 0) rootCommand = rootCommand.substring(namespaceSeparator + 1);

        if (!Set.of("spawn", "afk", "home", "homes", "rtp").contains(rootCommand)) return;

        if (CombatManager.isInCombat(player.getUniqueId())) {
            event.setCancelled(true);
            send(player, "§cYou cannot teleport out of FFA while in combat! §7Wait until your combat tag expires.");
            return;
        }

        // Clear the FFA fighter state first; the requested command then performs its own teleport.
        leave(player, false);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        Location to = event.getTo();
        if (to == null) return;
        boolean member = fighters.contains(player.getUniqueId());
        if (member) {
            if (!inFootprint(to) || to.getBlockY() > floorY + MAX_PLAYER_HEIGHT
                    || to.getBlockY() < arenaWorld.getMinHeight()) {
                event.setTo(event.getFrom());
                player.sendActionBar("§cYou cannot leave the FFA arena!");
            }
        } else if (!isStaff(player) && inFootprint(to) && !inFootprint(event.getFrom())) {
            event.setTo(event.getFrom());
            player.sendActionBar("§cUse /ffa to enter this arena.");
        }
    }


    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCreatureSpawn(CreatureSpawnEvent event) {
        if (inFootprint(event.getLocation())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockDropItems(BlockDropItemEvent event) {
        if (inFootprint(event.getBlock().getLocation())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onNonPlayerEntityDeath(EntityDeathEvent event) {
        if (event.getEntity() instanceof Player) return;
        if (!inFootprint(event.getEntity().getLocation())) return;
        event.getDrops().clear();
        event.setDroppedExp(0);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        if (isBarrierBoundary(block.getLocation())) {
            event.setCancelled(true);
            return;
        }
        if (!inFootprint(block.getLocation())) return;

        Player player = event.getPlayer();
        boolean staff = isStaff(player);
        if (!fighters.contains(player.getUniqueId()) || !isInteriorBlock(block)) {
            if (!staff) {
                event.setCancelled(true);
                return;
            }
        }

        // Remember every permitted player break in the FFA footprint, regardless of tool.
        BlockData original = block.getBlockData().clone();
        remember(block, original);
        String key = blockKey(block);
        Location blockLocation = block.getLocation().clone();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!configured || arenaWorld == null || !arenaWorld.equals(blockLocation.getWorld())) return;
            BlockData saved = changedBlocks.get(key);
            if (saved == null) return;
            Block current = arenaWorld.getBlockAt(blockLocation);
            if (!current.getBlockData().getAsString().equals(saved.getAsString())) {
                current.setBlockData(saved, false);
            }
            changedBlocks.remove(key);
            saveData();
        }, 40L);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onPlace(BlockPlaceEvent event) {
        if (isBarrierBoundary(event.getBlock().getLocation())) {
            event.setCancelled(true);
            return;
        }
        if (!inFootprint(event.getBlock().getLocation())) return;
        Player player = event.getPlayer();
        if (!fighters.contains(player.getUniqueId()) || !isInteriorBlock(event.getBlock())) {
            if (!isStaff(player)) event.setCancelled(true);
            return;
        }
        remember(event.getBlock(), event.getBlockReplacedState().getBlockData());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        boolean sourceInside = inFootprint(event.getEntity().getLocation());
        Iterator<Block> iterator = event.blockList().iterator();
        while (iterator.hasNext()) {
            Block block = iterator.next();
            if (!inFootprint(block.getLocation())) {
                if (sourceInside) iterator.remove();
                continue;
            }
            if (!sourceInside) {
                iterator.remove();
                continue;
            }
            remember(block, block.getBlockData());
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        boolean sourceInside = inFootprint(event.getBlock().getLocation());
        Iterator<Block> iterator = event.blockList().iterator();
        while (iterator.hasNext()) {
            Block block = iterator.next();
            if (!inFootprint(block.getLocation()) || !sourceInside) {
                iterator.remove();
                continue;
            }
            remember(block, block.getBlockData());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityChangeBlock(EntityChangeBlockEvent event) {
        if (inFootprint(event.getBlock().getLocation())) {
            remember(event.getBlock(), event.getBlock().getBlockData());
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFluid(BlockFromToEvent event) {
        if (inFootprint(event.getBlock().getLocation()) || inFootprint(event.getToBlock().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFireIgnite(BlockIgniteEvent event) {
        if (inFootprint(event.getBlock().getLocation())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBurn(BlockBurnEvent event) {
        if (inFootprint(event.getBlock().getLocation())) remember(event.getBlock(), event.getBlock().getBlockData());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        if (inFootprint(event.getBlock().getLocation())
                || event.getBlocks().stream().anyMatch(block -> inFootprint(block.getLocation()))) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        if (inFootprint(event.getBlock().getLocation())
                || event.getBlocks().stream().anyMatch(block -> inFootprint(block.getLocation()))) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        if (!fighters.remove(player.getUniqueId())) return;
        // FFA deaths always drop the player's gear, even if global keep-inventory is enabled.
        event.setKeepInventory(false);
        event.setKeepLevel(false);
        returnLocations.remove(player.getUniqueId());
        player.sendMessage("§c[FFA] You died and dropped your gear. Use /ffa to fight again.");
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        // Keep the fighter marker until CombatManager has a chance to kill combat-loggers.
        // That death must still be treated as an FFA death so their gear is dropped.
        returnLocations.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        fighters.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        // Death in FFA uses the server's normal respawn location.
    }

    public void shutdown() {
        if (resetTask != null) resetTask.cancel();
        if (saveTask != null) saveTask.cancel();
        saveData();
    }
}
