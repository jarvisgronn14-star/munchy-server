package dev.munchysmp.core;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Statistic;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.NamespacedKey;
import org.bukkit.persistence.PersistentDataType;

import java.io.File;
import java.io.IOException;
import java.util.*;

public final class LeaderboardMenus implements CommandExecutor, Listener {
    private static final String MENU = "§5§lMunchy Leaderboards";
    private static final String RICH = "§2§lRichest Players";
    private static final String TOP = "§5§lTop: ";
    private final MunchySMP plugin;
    private final File statsFile;
    private final YamlConfiguration statsData;
    private final NamespacedKey actionKey;

    public LeaderboardMenus(MunchySMP plugin) {
        this.plugin = plugin;
        this.statsFile = new File(plugin.getDataFolder(), "player-statistics.yml");
        this.statsData = YamlConfiguration.loadConfiguration(statsFile);
        this.actionKey = new NamespacedKey(plugin, "leaderboard_action");
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, () -> saveStats(statsData), 100L, 100L);
    }

    private YamlConfiguration loadStats() {
        return statsData;
    }

    private void saveStats(YamlConfiguration data) {
        try {
            plugin.getDataFolder().mkdirs();
            data.save(statsFile);
        } catch (IOException ex) {
            plugin.getLogger().severe("Could not save player statistics: " + ex.getMessage());
        }
    }

    private void increment(UUID id, String key) {
        String path = id + "." + key;
        statsData.set(path, statsData.getLong(path, 0L) + 1L);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        increment(event.getPlayer().getUniqueId(), "blocks-broken");
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        increment(event.getPlayer().getUniqueId(), "blocks-placed");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Players only.");
            return true;
        }
        String name = command.getName().toLowerCase(Locale.ROOT);
        if (name.equals("baltop")) {
            openRichest(player);
            return true;
        }
        if (name.equals("lead") && args.length > 0 && !args[0].equalsIgnoreCase("boards")) {
            player.sendMessage("§eUsage: /lead boards");
            return true;
        }
        openMenu(player);
        return true;
    }

    private ItemStack icon(Material material, String name, String action, String... lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        meta.setLore(Arrays.asList(lore));
        if (action != null) meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, action);
        item.setItemMeta(meta);
        return item;
    }

    private void openMenu(Player player) {
        Inventory inv = Bukkit.createInventory(null, 27, MENU);
        inv.setItem(10, icon(Material.GOLD_INGOT, "§a§lMost Money", "money", "§7Richest players"));
        inv.setItem(11, icon(Material.DIAMOND_PICKAXE, "§b§lBlocks Broken", "blocks-broken", "§7Most blocks mined"));
        inv.setItem(12, icon(Material.BRICKS, "§6§lBlocks Placed", "blocks-placed", "§7Most blocks placed"));
        inv.setItem(14, icon(Material.AMETHYST_SHARD, "§5§lShards", "shards", "§7Players with the most shards"));
        inv.setItem(16, icon(Material.DIAMOND_SWORD, "§c§lKills", "kills", "§7Highest player kills"));
        inv.setItem(21, icon(Material.SKELETON_SKULL, "§c§lDeaths", "deaths", "§7Most deaths"));
        inv.setItem(23, icon(Material.CLOCK, "§a§lPlaytime", "playtime", "§7Most time played"));
        player.openInventory(inv);
    }

    private void openRichest(Player player) {
        openTop(player, "money", RICH);
    }

    private void openTop(Player viewer, String type, String title) {
        Inventory inv = Bukkit.createInventory(null, 54, title);
        List<OfflinePlayer> players = new ArrayList<>(Arrays.asList(Bukkit.getOfflinePlayers()));
        players.removeIf(p -> !p.isOnline() && !p.hasPlayedBefore());
        YamlConfiguration statsSnapshot = loadStats();
        YamlConfiguration shardSnapshot = YamlConfiguration.loadConfiguration(new File(plugin.getDataFolder(), "shards.yml"));
        Map<UUID, Double> values = new HashMap<>();
        for (OfflinePlayer p : players) values.put(p.getUniqueId(), value(p, type, statsSnapshot, shardSnapshot));
        players.sort((left, right) -> Double.compare(values.getOrDefault(right.getUniqueId(), 0d), values.getOrDefault(left.getUniqueId(), 0d)));
        int[] slots = java.util.stream.IntStream.range(0, 54).toArray();
        int shown = Math.min(slots.length, players.size());
        for (int i = 0; i < shown; i++) {
            OfflinePlayer target = players.get(i);
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta meta = (SkullMeta) head.getItemMeta();
            if (target.getName() != null) meta.setOwningPlayer(target);
            String display = target.getName() == null ? target.getUniqueId().toString().substring(0, 8) : target.getName();
            meta.setDisplayName("§e#" + (i + 1) + " §f" + display);
            meta.setLore(List.of("§7" + label(type) + ": §a" + formatted(type, values.getOrDefault(target.getUniqueId(), 0d))));
            head.setItemMeta(meta);
            inv.setItem(slots[i], head);
        }
        if (shown == 0) inv.setItem(22, icon(Material.BARRIER, "§cNo player data yet", null, "§7Play to start the leaderboard."));
        if (!type.equals("money")) inv.setItem(49, icon(Material.ARROW, "§cBack", "back", "§7Return to leaderboards"));
        viewer.openInventory(inv);
    }

    public List<String> topEntries(String type, int limit) {
        List<OfflinePlayer> players = new ArrayList<>(Arrays.asList(Bukkit.getOfflinePlayers()));
        players.removeIf(p -> !p.isOnline() && !p.hasPlayedBefore());
        YamlConfiguration shardSnapshot = YamlConfiguration.loadConfiguration(new File(plugin.getDataFolder(), "shards.yml"));
        Map<UUID, Double> values = new HashMap<>();
        for (OfflinePlayer player : players) {
            values.put(player.getUniqueId(), value(player, type, statsData, shardSnapshot));
        }
        players.sort((left, right) -> Double.compare(
                values.getOrDefault(right.getUniqueId(), 0d),
                values.getOrDefault(left.getUniqueId(), 0d)));
        List<String> lines = new ArrayList<>();
        int shown = Math.min(Math.max(0, limit), players.size());
        for (int i = 0; i < shown; i++) {
            OfflinePlayer target = players.get(i);
            String name = target.getName() == null ? "Unknown" : target.getName();
            lines.add("§e#" + (i + 1) + " §f" + name + " §8» §a"
                    + formatted(type, values.getOrDefault(target.getUniqueId(), 0d)));
        }
        return lines;
    }

    private String label(String type) {
        return switch (type) {
            case "money" -> "Money";
            case "blocks-broken" -> "Blocks Broken";
            case "blocks-placed" -> "Blocks Placed";
            case "shards" -> "Shards";
            case "kills" -> "Kills";
            case "deaths" -> "Deaths";
            default -> "Playtime";
        };
    }

    private double value(OfflinePlayer player, String type, YamlConfiguration stats, YamlConfiguration shards) {
        return switch (type) {
            case "money" -> plugin.economy().balance(player);
            case "blocks-broken" -> stats.getLong(player.getUniqueId() + ".blocks-broken", 0L);
            case "blocks-placed" -> stats.getLong(player.getUniqueId() + ".blocks-placed", 0L);
            case "shards" -> shards.getLong(player.getUniqueId().toString(), 0L);
            case "kills" -> player.getStatistic(Statistic.PLAYER_KILLS);
            case "deaths" -> player.getStatistic(Statistic.DEATHS);
            default -> player.getStatistic(Statistic.PLAY_ONE_MINUTE);
        };
    }

    private String formatted(String type, double amount) {
        if (type.equals("money")) return plugin.money(amount);
        if (type.equals("playtime")) {
            long minutes = (long) amount / 1200L;
            return (minutes / 60L) + "h " + (minutes % 60L) + "m";
        }
        return MunchySMP.compactNumber((long) amount);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        String title = event.getView().getTitle();
        if (!title.equals(MENU) && !title.equals(RICH) && !title.startsWith(TOP)) return;
        event.setCancelled(true);
        if (event.getClickedInventory() != event.getView().getTopInventory()) return;
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || !clicked.hasItemMeta()) return;
        String action = clicked.getItemMeta().getPersistentDataContainer().get(actionKey, PersistentDataType.STRING);
        if (action == null) return;
        if (action.equals("back")) {
            openMenu(player);
        } else if (title.equals(MENU)) {
            openTop(player, action, TOP + label(action));
        }
    }
}
