package dev.munchysmp.core;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public final class RegionProtectionManager implements CommandExecutor, Listener {
    private final JavaPlugin plugin;
    private final Map<UUID, Location> pos1 = new HashMap<>();
    private final Map<UUID, Location> pos2 = new HashMap<>();

    public RegionProtectionManager(JavaPlugin plugin) {
        this.plugin = plugin;
        plugin.getConfig().addDefault("protection.regions", new HashMap<String, Object>());
        plugin.getConfig().options().copyDefaults(true);
        plugin.saveConfig();
        // Existing spawn regions created before this update also receive the physical barrier.
        if (!plugin.getConfig().getBoolean("protection.spawn-barrier-built", false)) {
            String spawnPath = "protection.regions.spawn.";
            if (plugin.getConfig().getStringList("protection.region-names").stream()
                    .anyMatch(name -> name.equalsIgnoreCase("spawn"))
                    && plugin.getConfig().contains(spawnPath + "world")) {
                World world = Bukkit.getWorld(plugin.getConfig().getString(spawnPath + "world", ""));
                if (world != null) {
                    buildSpawnBarrier(world,
                            plugin.getConfig().getInt(spawnPath + "min-x"),
                            plugin.getConfig().getInt(spawnPath + "max-x"),
                            plugin.getConfig().getInt(spawnPath + "min-z"),
                            plugin.getConfig().getInt(spawnPath + "max-z"));
                    plugin.getConfig().set("protection.spawn-barrier-built", true);
                    plugin.saveConfig();
                }
            }
        }
    }

    private boolean isStaff(CommandSender sender) {
        return sender.isOp() || sender.hasPermission("munchysmp.owner") || sender.hasPermission("munchysmp.dev");
    }

    private String key(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    private boolean validName(String name) {
        return name != null && name.matches("[A-Za-z0-9_-]{1,32}");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!isStaff(sender)) {
            sender.sendMessage(ChatColor.RED + "Only Owner and Dev can manage protected regions.");
            return true;
        }
        if (args.length == 0) {
            sender.sendMessage(ChatColor.YELLOW + "Protection commands:");
            sender.sendMessage(ChatColor.GOLD + "/protect pos1" + ChatColor.GRAY + " - Set first corner");
            sender.sendMessage(ChatColor.GOLD + "/protect pos2" + ChatColor.GRAY + " - Set second corner");
            sender.sendMessage(ChatColor.GOLD + "/protect create <name>" + ChatColor.GRAY + " - Save a region");
            sender.sendMessage(ChatColor.GOLD + "/protect delete <name>" + ChatColor.GRAY + " - Delete a region");
            sender.sendMessage(ChatColor.GOLD + "/protect list" + ChatColor.GRAY + " - List regions");
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("list")) {
            List<String> names = plugin.getConfig().getStringList("protection.region-names");
            if (names.isEmpty()) sender.sendMessage(ChatColor.YELLOW + "There are no protected regions.");
            else sender.sendMessage(ChatColor.GREEN + "Protected regions: " + ChatColor.WHITE + String.join(", ", names));
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage(ChatColor.RED + "This command must be used in-game.");
            return true;
        }
        UUID id = player.getUniqueId();
        if (sub.equals("pos1") || sub.equals("pos2")) {
            Location location = player.getLocation().getBlock().getLocation();
            (sub.equals("pos1") ? pos1 : pos2).put(id, location);
            sender.sendMessage(ChatColor.GREEN + sub + " set at " + location.getBlockX() + ", "
                    + location.getBlockY() + ", " + location.getBlockZ() + " in " + location.getWorld().getName() + ".");
            return true;
        }
        if (sub.equals("create")) {
            if (args.length != 2 || !validName(args[1])) {
                sender.sendMessage(ChatColor.RED + "Usage: /protect create <name> (letters, numbers, _ and - only; max 32 characters)");
                return true;
            }
            Location a = pos1.get(id), b = pos2.get(id);
            if (a == null || b == null) {
                sender.sendMessage(ChatColor.RED + "Set both corners first using /protect pos1 and /protect pos2.");
                return true;
            }
            if (!a.getWorld().equals(b.getWorld())) {
                sender.sendMessage(ChatColor.RED + "Both corners must be in the same world.");
                return true;
            }
            String name = key(args[1]);
            List<String> names = plugin.getConfig().getStringList("protection.region-names");
            if (names.stream().anyMatch(existing -> existing.equalsIgnoreCase(name))) {
                sender.sendMessage(ChatColor.RED + "A region with that name already exists.");
                return true;
            }
            String path = "protection.regions." + name + ".";
            plugin.getConfig().set(path + "world", a.getWorld().getName());
            plugin.getConfig().set(path + "min-x", Math.min(a.getBlockX(), b.getBlockX()));
            plugin.getConfig().set(path + "min-y", Math.min(a.getBlockY(), b.getBlockY()));
            plugin.getConfig().set(path + "min-z", Math.min(a.getBlockZ(), b.getBlockZ()));
            plugin.getConfig().set(path + "max-x", Math.max(a.getBlockX(), b.getBlockX()));
            plugin.getConfig().set(path + "max-y", Math.max(a.getBlockY(), b.getBlockY()));
            plugin.getConfig().set(path + "max-z", Math.max(a.getBlockZ(), b.getBlockZ()));
            names.add(name);
            plugin.getConfig().set("protection.region-names", names);
            plugin.saveConfig();
            if (name.equalsIgnoreCase("spawn")) {
                buildSpawnBarrier(a.getWorld(), Math.min(a.getBlockX(), b.getBlockX()),
                        Math.max(a.getBlockX(), b.getBlockX()), Math.min(a.getBlockZ(), b.getBlockZ()),
                        Math.max(a.getBlockZ(), b.getBlockZ()));
                sender.sendMessage(ChatColor.YELLOW + "Building the full-height spawn barrier around the saved border...");
            }
            sender.sendMessage(ChatColor.GREEN + "Protected region '" + name + "' created.");
            return true;
        }
        if (sub.equals("delete")) {
            if (args.length != 2) {
                sender.sendMessage(ChatColor.RED + "Usage: /protect delete <name>");
                return true;
            }
            String name = key(args[1]);
            List<String> names = plugin.getConfig().getStringList("protection.region-names");
            boolean removed = names.removeIf(existing -> existing.equalsIgnoreCase(name));
            if (!removed) {
                sender.sendMessage(ChatColor.RED + "That protected region does not exist.");
                return true;
            }
            plugin.getConfig().set("protection.regions." + name, null);
            plugin.getConfig().set("protection.region-names", names);
            plugin.saveConfig();
            sender.sendMessage(ChatColor.GREEN + "Protected region '" + name + "' deleted.");
            return true;
        }
        sender.sendMessage(ChatColor.RED + "Unknown subcommand. Use /protect for help.");
        return true;
    }


    private void buildSpawnBarrier(World world, int minX, int maxX, int minZ, int maxZ) {
        // Build a continuous invisible wall from the world's bottom to its build ceiling.
        final int minY = world.getMinHeight();
        final int maxY = world.getMaxHeight() - 1;
        final int perimeter = (maxX - minX + 1) * 2 + Math.max(0, maxZ - minZ - 1) * 2;
        final long total = (long) (maxY - minY + 1) * perimeter;
        final long[] cursor = {0L};
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            int processed = 0;
            while (cursor[0] < total && processed < 2000) {
                long index = cursor[0]++;
                int y = minY + (int) (index / perimeter);
                int edge = (int) (index % perimeter);
                int x, z;
                int width = maxX - minX + 1;
                int depth = maxZ - minZ + 1;
                if (edge < width) { x = minX + edge; z = minZ; }
                else if (edge < width * 2) { x = minX + edge - width; z = maxZ; }
                else if (edge < width * 2 + Math.max(0, depth - 2)) {
                    x = minX; z = minZ + 1 + edge - width * 2;
                } else {
                    x = maxX; z = minZ + 1 + edge - width * 2 - Math.max(0, depth - 2);
                }
                world.getBlockAt(x, y, z).setType(Material.BARRIER, false);
                processed++;
            }
            if (cursor[0] >= total) task.cancel();
        }, 1L, 1L);
    }

    private boolean isProtected(Location location) {
        if (location == null || location.getWorld() == null) return false;
        for (String name : plugin.getConfig().getStringList("protection.region-names")) {
            String path = "protection.regions." + key(name) + ".";
            if (!location.getWorld().getName().equals(plugin.getConfig().getString(path + "world"))) continue;
            int x = location.getBlockX(), y = location.getBlockY(), z = location.getBlockZ();
            if (x >= plugin.getConfig().getInt(path + "min-x") && x <= plugin.getConfig().getInt(path + "max-x")
                    && y >= plugin.getConfig().getInt(path + "min-y") && y <= plugin.getConfig().getInt(path + "max-y")
                    && z >= plugin.getConfig().getInt(path + "min-z") && z <= plugin.getConfig().getInt(path + "max-z")) return true;
        }
        return false;
    }

    private boolean canBuild(Player player, Location location) {
        return (player.hasPermission("munchysmp.owner") || player.hasPermission("munchysmp.dev")) || !isProtected(location);
    }

    private boolean isStaff(Player player) {
        return player.isOp() || player.hasPermission("munchysmp.owner") || player.hasPermission("munchysmp.dev");
    }


    @EventHandler(priority = org.bukkit.event.EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCreatureSpawn(CreatureSpawnEvent event) {
        Location location = event.getLocation();
        if (isProtected(location) || isInsideAfkArea(location)) {
            event.setCancelled(true);
        }
    }

    private boolean isInsideAfkArea(Location location) {
        if (location == null || location.getWorld() == null
                || !plugin.getConfig().getBoolean("afk-area.enabled", false)) return false;
        String world1 = plugin.getConfig().getString("afk-area.pos1.world", "");
        String world2 = plugin.getConfig().getString("afk-area.pos2.world", "");
        if (!location.getWorld().getName().equals(world1) || !world1.equals(world2)) return false;
        int x = location.getBlockX(), y = location.getBlockY(), z = location.getBlockZ();
        return x >= Math.min(plugin.getConfig().getInt("afk-area.pos1.x"), plugin.getConfig().getInt("afk-area.pos2.x"))
                && x <= Math.max(plugin.getConfig().getInt("afk-area.pos1.x"), plugin.getConfig().getInt("afk-area.pos2.x"))
                && y >= Math.min(plugin.getConfig().getInt("afk-area.pos1.y"), plugin.getConfig().getInt("afk-area.pos2.y"))
                && y <= Math.max(plugin.getConfig().getInt("afk-area.pos1.y"), plugin.getConfig().getInt("afk-area.pos2.y"))
                && z >= Math.min(plugin.getConfig().getInt("afk-area.pos1.z"), plugin.getConfig().getInt("afk-area.pos2.z"))
                && z <= Math.max(plugin.getConfig().getInt("afk-area.pos1.z"), plugin.getConfig().getInt("afk-area.pos2.z"));
    }

    @EventHandler(priority = org.bukkit.event.EventPriority.HIGHEST, ignoreCancelled = false)
    public void onPlayerDamagePlayer(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;

        Player attacker = null;
        if (event.getDamager() instanceof Player player) {
            attacker = player;
        } else if (event.getDamager() instanceof Projectile projectile
                && projectile.getShooter() instanceof Player player) {
            attacker = player;
        }

        if (attacker == null) return;
        if (isProtected(victim.getLocation()) || isProtected(attacker.getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = org.bukkit.event.EventPriority.HIGHEST, ignoreCancelled = false)
    public void onBreak(BlockBreakEvent event) {
        if (!canBuild(event.getPlayer(), event.getBlock().getLocation())) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(ChatColor.RED + "You cannot break blocks in this protected area.");
        }
    }

    @EventHandler(priority = org.bukkit.event.EventPriority.HIGHEST, ignoreCancelled = false)
    public void onPlace(BlockPlaceEvent event) {
        if (!canBuild(event.getPlayer(), event.getBlock().getLocation())) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(ChatColor.RED + "You cannot place blocks in this protected area.");
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        Block block = event.getClickedBlock();
        if (block != null && !canBuild(event.getPlayer(), block.getLocation())) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(ChatColor.RED + "You cannot interact with blocks in this protected area.");
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent event) {
        if (!canBuild(event.getPlayer(), event.getBlock().getLocation())) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent event) {
        if (!canBuild(event.getPlayer(), event.getBlock().getLocation())) event.setCancelled(true);
    }

    @EventHandler
    public void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(block -> isProtected(block.getLocation()));
    }

    @EventHandler
    public void onBlockExplode(BlockExplodeEvent event) {
        // Respawn anchors are intentionally allowed to damage the protected Spawn world.
        if (event.getBlock().getType() == Material.RESPAWN_ANCHOR) return;
        event.blockList().removeIf(block -> isProtected(block.getLocation()));
    }
}
