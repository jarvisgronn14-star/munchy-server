package dev.munchysmp.core;

import net.md_5.bungee.api.ChatColor;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.NamespacedKey;
import org.bukkit.util.Vector;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class ServerNpcManager implements CommandExecutor, TabCompleter, Listener {
    private static final List<String> BOARD_TYPES = List.of("money", "shards", "kills", "playtime");
    private final MunchySMP plugin;
    private final LeaderboardMenus leaderboards;
    private final File file;
    private final YamlConfiguration data;
    private final NamespacedKey markerKey;
    private final NamespacedKey typeKey;
    private final List<Entity> spawned = new ArrayList<>();

    public ServerNpcManager(MunchySMP plugin, LeaderboardMenus leaderboards) {
        this.plugin = plugin;
        this.leaderboards = leaderboards;
        this.file = new File(plugin.getDataFolder(), "npcs.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
        this.markerKey = new NamespacedKey(plugin, "server_npc");
        this.typeKey = new NamespacedKey(plugin, "server_npc_type");
        Bukkit.getPluginManager().registerEvents(this, plugin);
        removeOldEntities();
        loadConfigured();
        Bukkit.getScheduler().runTaskTimer(plugin, this::refreshBoards, 20L * 30L, 20L * 60L);
    }

    private void removeOldEntities() {
        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntities()) {
                if (entity.getPersistentDataContainer().has(markerKey, PersistentDataType.BYTE)) entity.remove();
            }
        }
    }

    private void loadConfigured() {
        for (String type : BOARD_TYPES) {
            if (data.isConfigurationSection("boards." + type)) spawnBoard(type, readLocation("boards." + type));
        }
        if (data.isConfigurationSection("npcs.rtp")) spawnRtp(readLocation("npcs.rtp"));
    }

    private Location readLocation(String path) {
        World world = Bukkit.getWorld(data.getString(path + ".world", ""));
        if (world == null) return null;
        return new Location(world, data.getDouble(path + ".x"), data.getDouble(path + ".y"),
                data.getDouble(path + ".z"), (float) data.getDouble(path + ".yaw"),
                (float) data.getDouble(path + ".pitch"));
    }

    private void saveLocation(String path, Location location) {
        data.set(path + ".world", location.getWorld().getName());
        data.set(path + ".x", location.getX());
        data.set(path + ".y", location.getY());
        data.set(path + ".z", location.getZ());
        data.set(path + ".yaw", location.getYaw());
        data.set(path + ".pitch", location.getPitch());
        save();
    }

    private void save() {
        try {
            plugin.getDataFolder().mkdirs();
            data.save(file);
        } catch (IOException ex) {
            plugin.getLogger().severe("Could not save NPC locations: " + ex.getMessage());
        }
    }

    private void mark(Entity entity, String type) {
        entity.getPersistentDataContainer().set(markerKey, PersistentDataType.BYTE, (byte) 1);
        entity.getPersistentDataContainer().set(typeKey, PersistentDataType.STRING, type);
        spawned.add(entity);
    }

    private void removeExistingInChunk(Location location, String type) {
        // Entities in unloaded chunks are not returned by the startup-wide scan.
        // Load the configured location's chunk and remove matching persistent displays
        // before spawning replacements, preventing duplicates after a restart.
        for (Entity entity : location.getChunk().getEntities()) {
            String existingType = entity.getPersistentDataContainer().get(typeKey, PersistentDataType.STRING);
            if (type.equals(existingType)
                    && entity.getPersistentDataContainer().has(markerKey, PersistentDataType.BYTE)) {
                entity.remove();
                spawned.remove(entity);
            }
        }
    }

    private void removeNearbyDuplicates(Location location, String type) {
        // A previous plugin build may have left more than one display at the
        // configured location. Remove every marked copy in the display area
        // before creating the single replacement.
        for (Entity entity : location.getWorld().getNearbyEntities(location, 1.5, 3.0, 1.5)) {
            String existingType = entity.getPersistentDataContainer().get(typeKey, PersistentDataType.STRING);
            if (type.equals(existingType)
                    && entity.getPersistentDataContainer().has(markerKey, PersistentDataType.BYTE)) {
                entity.remove();
                spawned.remove(entity);
            }
        }
    }

    private void spawnBoard(String type, Location base) {
        if (base == null || base.getWorld() == null) return;
        removeExistingInChunk(base, "board:" + type);
        removeNearbyDuplicates(base, "board:" + type);
        TextDisplay display = base.getWorld().spawn(base.clone().add(0, 1.8, 0), TextDisplay.class);
        display.setBillboard(TextDisplay.Billboard.CENTER);
        display.setAlignment(TextDisplay.TextAlignment.CENTER);
        display.setSeeThrough(true);
        display.setShadowed(true);
        display.setDefaultBackground(false);
        display.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
        display.setLineWidth(360);
        display.setPersistent(true);
        mark(display, "board:" + type);
        updateBoard(display, type);
    }

    private void updateBoard(TextDisplay display, String type) {
        String title = switch (type) {
            case "money" -> "§a✦ TOP MONEY ✦";
            case "shards" -> "§d✦ TOP SHARDS ✦";
            case "kills" -> "§c✦ TOP KILLS ✦";
            default -> "§b✦ TOP PLAYTIME ✦";
        };
        StringBuilder text = new StringBuilder(title).append("\n§7SERVER LEADERBOARD\n\n");
        List<String> entries = leaderboards.topEntries(type, 10);
        if (entries.isEmpty()) text.append("§7No player data yet");
        else for (String entry : entries) text.append(entry).append('\n');
        text.append("\n§7See the full list with §a/leaderboard ").append(type);
        display.setText(text.toString());
    }

    private void refreshBoards() {
        for (Entity entity : new ArrayList<>(spawned)) {
            if (!(entity instanceof TextDisplay display) || !entity.isValid()) continue;
            String type = entity.getPersistentDataContainer().get(typeKey, PersistentDataType.STRING);
            if (type != null && type.startsWith("board:")) updateBoard(display, type.substring("board:".length()));
        }
    }

    private void spawnRtp(Location location) {
        if (location == null || location.getWorld() == null) return;
        removeExistingInChunk(location, "rtp");
        ArmorStand stand = location.getWorld().spawn(location, ArmorStand.class);
        stand.setVisible(true);
        stand.setGravity(false);
        stand.setInvulnerable(true);
        stand.setSilent(true);
        stand.setPersistent(true);
        stand.setCanPickupItems(false);
        stand.setArms(true);
        stand.setBasePlate(false);
        stand.setCustomName("§b§lRANDOM TELEPORT");
        stand.setCustomNameVisible(true);
        EntityEquipment equipment = stand.getEquipment();
        if (equipment != null) {
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta skull = (SkullMeta) head.getItemMeta();
            if (skull != null) {
                skull.setOwningPlayer(Bukkit.getOfflinePlayer("MunchySMP"));
                head.setItemMeta(skull);
            }
            equipment.setHelmet(head);
            equipment.setChestplate(leather(Material.LEATHER_CHESTPLATE, Color.fromRGB(112, 78, 57)));
            equipment.setLeggings(leather(Material.LEATHER_LEGGINGS, Color.fromRGB(105, 105, 105)));
            equipment.setBoots(leather(Material.LEATHER_BOOTS, Color.fromRGB(35, 35, 35)));
        }
        mark(stand, "rtp");
    }

    private ItemStack leather(Material material, Color color) {
        ItemStack item = new ItemStack(material);
        LeatherArmorMeta meta = (LeatherArmorMeta) item.getItemMeta();
        if (meta != null) {
            meta.setColor(color);
            item.setItemMeta(meta);
        }
        return item;
    }

    @EventHandler
    public void onNpcClick(PlayerInteractAtEntityEvent event) {
        Entity entity = event.getRightClicked();
        String type = entity.getPersistentDataContainer().get(typeKey, PersistentDataType.STRING);
        if (type == null) return;
        event.setCancelled(true);
        if (type.equals("rtp")) {
            event.getPlayer().performCommand("rtp");
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Players only.");
            return true;
        }
        if (!player.hasPermission("munchysmp.owner") && !player.hasPermission("munchysmp.dev")) {
            player.sendMessage(plugin.message("&cOnly the Owner and Dev can manage server NPCs."));
            return true;
        }
        if (args.length < 2 || (!args[0].equalsIgnoreCase("set") && !args[0].equalsIgnoreCase("remove"))) {
            player.sendMessage("§e/npc set <money|shards|kills|playtime|rtp>");
            player.sendMessage("§e/npc remove <money|shards|kills|playtime|rtp|all>");
            return true;
        }
        String action = args[0].toLowerCase(Locale.ROOT);
        String type = args[1].toLowerCase(Locale.ROOT);
        if (action.equals("set")) {
            if (!BOARD_TYPES.contains(type) && !type.equals("rtp")) {
                player.sendMessage("§cChoose money, shards, kills, playtime or rtp.");
                return true;
            }
            String path = BOARD_TYPES.contains(type) ? "boards." + type : "npcs.rtp";
            saveLocation(path, player.getLocation());
            removeType(BOARD_TYPES.contains(type) ? "board:" + type : "rtp");
            if (BOARD_TYPES.contains(type)) spawnBoard(type, player.getLocation());
            else spawnRtp(player.getLocation());
            player.sendMessage(plugin.message("&aPlaced the " + type + " " + (BOARD_TYPES.contains(type) ? "leaderboard" : "NPC") + "."));
            return true;
        }
        if (type.equals("all")) {
            for (String board : BOARD_TYPES) data.set("boards." + board, null);
            data.set("npcs.rtp", null);
            save();
            removeAll();
            player.sendMessage(plugin.message("&aRemoved all server NPCs and leaderboards."));
            return true;
        }
        if (!BOARD_TYPES.contains(type) && !type.equals("rtp")) {
            player.sendMessage("§cChoose money, shards, kills, playtime, rtp or all.");
            return true;
        }
        data.set(BOARD_TYPES.contains(type) ? "boards." + type : "npcs.rtp", null);
        save();
        removeType(BOARD_TYPES.contains(type) ? "board:" + type : "rtp");
        player.sendMessage(plugin.message("&aRemoved the " + type + " display."));
        return true;
    }

    private void removeType(String type) {
        for (Entity entity : new ArrayList<>(spawned)) {
            String found = entity.getPersistentDataContainer().get(typeKey, PersistentDataType.STRING);
            if (type.equals(found)) {
                entity.remove();
                spawned.remove(entity);
            }
        }
    }

    private void removeAll() {
        for (Entity entity : new ArrayList<>(spawned)) entity.remove();
        spawned.clear();
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) return List.of("set", "remove");
        if (args.length == 2 && args[0].equalsIgnoreCase("set")) {
            List<String> all = new ArrayList<>(BOARD_TYPES);
            all.add("rtp");
            return all;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("remove")) {
            List<String> all = new ArrayList<>(BOARD_TYPES);
            all.add("rtp");
            all.add("all");
            return all;
        }
        return List.of();
    }

    public void shutdown() {
        removeAll();
    }
}
