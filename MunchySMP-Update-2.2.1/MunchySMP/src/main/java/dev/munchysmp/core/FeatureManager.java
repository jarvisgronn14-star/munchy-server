package dev.munchysmp.core;

import io.papermc.paper.scoreboard.numbers.NumberFormat;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.entity.Item;
import org.bukkit.entity.EntityType;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.entity.Projectile;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.BanList;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.scoreboard.*;
import org.bukkit.Statistic;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;
import org.bukkit.persistence.PersistentDataType;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class FeatureManager implements CommandExecutor, Listener {
    private final MunchySMP plugin;
    private final RewardShulkerManager rewardShulkers;
    private final ExpandedEnderChestManager expandedEnderChests;
    private final Map<UUID, Boolean> staffMode = new HashMap<>();
    private final Map<UUID, String> staffPermCommandBypass = new HashMap<>();
    private final Map<UUID, Integer> staffPermPages = new HashMap<>();
    private final Set<UUID> frozen = new HashSet<>();
    private final Set<UUID> vanished = new HashSet<>();
    private final Set<UUID> drilling = new HashSet<>();
    private final Set<UUID> shardToolProcessing = new HashSet<>();
    private final Set<UUID> afk = new HashSet<>();
    private final Map<UUID, Scoreboard> scoreboards = new HashMap<>();
    private final File hourlyFile;
    private final YamlConfiguration hourlyData;
    private final Map<UUID, String> ranks = new HashMap<>();
    private final Map<UUID, org.bukkit.permissions.PermissionAttachment> attachments = new HashMap<>();
    private final File staffPermissionsFile;
    private final YamlConfiguration staffPermissions;
    private static final String STAFF_PERMS_HOME = "§5§lStaff Permissions";
    private static final String STAFF_PERMS_RANK = "§5§lPermissions: §d";
    private final Map<UUID, List<String>> suspicious = new HashMap<>();
    private final Map<UUID, UUID> susGuiTargets = new HashMap<>();
    private final Map<UUID, Deque<Long>> movementFlagTimes = new HashMap<>();
    private final Map<UUID, Long> recentTeleport = new HashMap<>();
    private static final String SUS_GUI_TITLE = "§4§lSuspicious Players";
    private static final String SUS_DETAIL_PREFIX = "§4§lSus Review: ";
    private final File rankFile, susFile, punishmentFile, clientLogFile, connectionLogFile;
    private final YamlConfiguration rankData, susData, punishments, clientLog, connectionLog;
    private final Map<Integer, ShopEntry> shopSlots = new HashMap<>();
    private final Map<UUID, Integer> shopQuantities = new HashMap<>();
    private final Map<UUID, String> shopCategories = new HashMap<>();
    private final Map<UUID, String> selectedBlockProducts = new HashMap<>();
    private final Map<UUID, Map<String, Integer>> blockQuantities = new HashMap<>();
    private static final String BLOCK_ITEM_PREFIX = "§5§lBlock: ";
    private final Set<UUID> awaitingShopQuantity = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Long> mutedUntil = new ConcurrentHashMap<>();
    private final File afkShardFile;
    private final YamlConfiguration afkShardData;
    private final File shardFile;
    private final YamlConfiguration shardData;
    private final File maintenanceFile;
    private final YamlConfiguration maintenanceData;
    private final Set<UUID> maintenanceWhitelist = ConcurrentHashMap.newKeySet();
    private volatile boolean maintenanceEnabled;

    private record ShopEntry(Material material, double price) {}

    public FeatureManager(MunchySMP plugin, RewardShulkerManager rewardShulkers, ExpandedEnderChestManager expandedEnderChests) {
        this.plugin = plugin;
        this.rewardShulkers = rewardShulkers;
        this.expandedEnderChests = expandedEnderChests;
        plugin.getConfig().addDefault("chat-filter.enabled", true);
        plugin.getConfig().addDefault("chat-filter.blocked-words", List.of(
                "nigger", "nigga", "coon", "kike", "chink", "gook", "spic", "wetback",
                "raghead", "towelhead", " honky "
        ));
        plugin.getConfig().options().copyDefaults(true);
        plugin.saveConfig();
        rankFile = new File(plugin.getDataFolder(), "ranks.yml");
        staffPermissionsFile = new File(plugin.getDataFolder(), "staff-permissions.yml");
        staffPermissions = load(staffPermissionsFile);
        seedStaffPermissions();
        susFile = new File(plugin.getDataFolder(), "sus.yml");
        punishmentFile = new File(plugin.getDataFolder(), "punishments.yml");
        clientLogFile = new File(plugin.getDataFolder(), "client-log.yml");
        connectionLogFile = new File(plugin.getDataFolder(), "connection-log.yml");
        hourlyFile = new File(plugin.getDataFolder(), "hourly-keys.yml");
        hourlyData = load(hourlyFile);
        afkShardFile = new File(plugin.getDataFolder(), "afk-shards.yml");
        afkShardData = load(afkShardFile);
        shardFile = new File(plugin.getDataFolder(), "shards.yml");
        shardData = load(shardFile);
        maintenanceFile = new File(plugin.getDataFolder(), "maintenance-whitelist.yml");
        maintenanceData = load(maintenanceFile);
        maintenanceEnabled = maintenanceData.getBoolean("enabled", false);
        for (String id : maintenanceData.getConfigurationSection("players") == null ? Collections.<String>emptySet() : maintenanceData.getConfigurationSection("players").getKeys(false)) {
            try { maintenanceWhitelist.add(UUID.fromString(id)); } catch (IllegalArgumentException ignored) { }
        }
        rankData = load(rankFile); susData = load(susFile); punishments = load(punishmentFile);
        clientLog = load(clientLogFile); connectionLog = load(connectionLogFile);
        for (String key : rankData.getKeys(false)) {
            try { ranks.put(UUID.fromString(key), rankData.getString(key, "default")); } catch (IllegalArgumentException ignored) {}
        }
        for (String key : susData.getKeys(false)) suspicious.put(UUID.fromString(key), new ArrayList<>(susData.getStringList(key)));
        ConfigurationSection muteSection = punishments.getConfigurationSection("muted-until");
        if (muteSection != null) for (String key : muteSection.getKeys(false)) {
            try { long expiry = muteSection.getLong(key); if (expiry > System.currentTimeMillis()) mutedUntil.put(UUID.fromString(key), expiry); } catch (IllegalArgumentException ignored) { }
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);
        ensureGlobalKeyallTimer();
        Bukkit.getScheduler().runTaskTimer(plugin, () -> { runGlobalKeyall(); for (Player online : Bukkit.getOnlinePlayers()) { updateScoreboard(online); updateTab(online); rewardAfkArea(online); removeBundles(online); } }, 20L, 20L);
    }

    private YamlConfiguration load(File f) {
        if (!f.exists()) try { plugin.getDataFolder().mkdirs(); f.createNewFile(); } catch (IOException e) { plugin.getLogger().warning(e.getMessage()); }
        return YamlConfiguration.loadConfiguration(f);
    }
    private void save(YamlConfiguration y, File f) { try { y.save(f); } catch (IOException e) { plugin.getLogger().severe(e.getMessage()); } }
    private void seedStaffPermissions() {
        Map<String, List<String>> defaults = Map.of("sradmin", List.of("admin", "mod", "staff"), "admin", List.of("mod", "staff"), "srmod", List.of("mod", "staff"), "mod", List.of("mod"), "srhelper", List.of("staff"), "helper", List.of());
        for (var entry : defaults.entrySet()) {
            String base = "ranks." + entry.getKey();
            if (!staffPermissions.contains(base)) for (String permission : List.of("admin", "mod", "staff")) staffPermissions.set(base + "." + permission, entry.getValue().contains(permission));
        }
        save(staffPermissions, staffPermissionsFile);
    }
    private boolean isOwnerOrDev(CommandSender sender) {
        if (sender instanceof Player player) {
            String rank = ranks.getOrDefault(player.getUniqueId(), "default");
            return rank.equalsIgnoreCase("owner") || rank.equalsIgnoreCase("dev");
        }
        return sender.hasPermission("munchysmp.owner") || sender.hasPermission("munchysmp.dev");
    }
    private boolean allowed(CommandSender sender, String permission) {
        if (isOwnerOrDev(sender)) return true;
        if (sender instanceof Player player && staffPermCommandBypass.containsKey(player.getUniqueId())) return true;
        if (sender.hasPermission(permission)) return true;
        sender.sendMessage(plugin.message("&cNo permission."));
        return false;
    }
    private boolean allowedCommand(CommandSender sender, String command, String fallbackPermission) {
        if (isOwnerOrDev(sender)) return true;
        if (sender instanceof Player player) {
            String key = "players." + player.getUniqueId() + ".command." + command;
            if (staffPermissions.contains(key)) {
                if (staffPermissions.getBoolean(key)) return true;
                sender.sendMessage(plugin.message("&cYou do not have permission to use /" + command + "."));
                return false;
            }
        }
        return allowed(sender, fallbackPermission);
    }
    private ItemStack item(Material m, String name, String... lore) { ItemStack i = new ItemStack(m); ItemMeta meta=i.getItemMeta(); meta.setDisplayName(MunchySMP.color(name)); meta.setLore(Arrays.stream(lore).flatMap(line -> Arrays.stream(line.split("\\n"))).map(MunchySMP::color).toList()); i.setItemMeta(meta); return i; }

    public void applyRank(Player p) {
        String rank = ranks.getOrDefault(p.getUniqueId(), "default").toLowerCase(Locale.ROOT);
        org.bukkit.permissions.PermissionAttachment old = attachments.remove(p.getUniqueId());
        if (old != null) p.removeAttachment(old);
        org.bukkit.permissions.PermissionAttachment attachment = p.addAttachment(plugin);
        attachment.setPermission("munchysmp.member", true);
        if (p.getName().equalsIgnoreCase("MunchyPig")) attachment.setPermission("munchysmp.rank", true);
        switch (rank) {
            case "owner", "dev" -> { for (String permission : EDITABLE_PERMS) attachment.setPermission("munchysmp." + permission, true); }
            case "sradmin", "admin", "srmod", "mod", "srhelper", "helper" -> {
                for (String permission : List.of("admin", "mod", "staff"))
                    if (staffPermissions.getBoolean("ranks." + rank + "." + permission, false)) attachment.setPermission("munchysmp." + permission, true);
            }
            case "pig+" -> { for (String tier : List.of("vip","elite","prime","pig","pig+","media","media+")) attachment.setPermission("munchysmp.kit." + tier, true); }
            case "pig" -> { for (String tier : List.of("vip","elite","prime","pig")) attachment.setPermission("munchysmp.kit." + tier, true); }
            case "prime" -> { for (String tier : List.of("vip","elite","prime")) attachment.setPermission("munchysmp.kit." + tier, true); }
            case "elite" -> { for (String tier : List.of("vip","elite")) attachment.setPermission("munchysmp.kit." + tier, true); }
            case "vip" -> attachment.setPermission("munchysmp.kit.vip", true);
            case "media" -> attachment.setPermission("munchysmp.kit.media", true);
            case "media+" -> { attachment.setPermission("munchysmp.kit.media", true); attachment.setPermission("munchysmp.kit.media+", true); }
        }
        if (!rank.equals("owner") && !rank.equals("dev")) {
            for (String permission : EDITABLE_PERMS) {
                String key = "players." + p.getUniqueId() + "." + permission;
                if (staffPermissions.contains(key)) attachment.setPermission("munchysmp." + permission, staffPermissions.getBoolean(key));
            }
        }
        attachments.put(p.getUniqueId(), attachment);
        p.setDisplayName(rankPrefix(p) + "§f" + p.getName());
        p.setPlayerListName(rankPrefix(p) + "§f" + p.getName() + " §8(" + p.getPing() + "ms)");
        p.setPlayerListOrder(rankOrder(rank));
        updateTab(p);
    }

    private int rankOrder(String rank) {
        return switch (rank) {
            case "owner" -> 0;
            case "dev" -> 1;
            case "sradmin" -> 2;
            case "admin" -> 3;
            case "srmod" -> 4;
            case "mod" -> 5;
            case "srhelper" -> 6;
            case "helper" -> 7;
            case "pig+" -> 8;
            case "media+" -> 9;
            case "pig" -> 10;
            case "media" -> 11;
            case "prime" -> 12;
            case "elite" -> 13;
            case "vip" -> 14;
            default -> 15;
        };
    }

    private String rankPrefix(Player p) {
        String rank = ranks.getOrDefault(p.getUniqueId(), "default").toLowerCase(Locale.ROOT);
        return switch(rank) {
            case "owner" -> MunchySMP.color("&a&lOWNER ");
            case "dev" -> MunchySMP.color("&b&lDEV ");
            case "sradmin" -> MunchySMP.color("&c&lSRADMIN ");
            case "admin" -> MunchySMP.color("&cADMIN ");
            case "srmod" -> MunchySMP.color("&f&lSRMOD ");
            case "mod" -> MunchySMP.color("&fMOD ");
            case "srhelper" -> MunchySMP.color("&d&lSRHELPER ");
            case "helper" -> MunchySMP.color("&dHELPER ");
            case "pig+" -> "§c§l[P§6I§eG§a+§b] ";
            case "media+" -> MunchySMP.color("&f&lMEDIA+ ");
            case "pig" -> MunchySMP.color("&dPIG ");
            case "media" -> MunchySMP.color("&5MEDIA ");
            case "prime" -> MunchySMP.color("&9PRIME ");
            case "elite" -> MunchySMP.color("&6ELITE ");
            case "vip" -> MunchySMP.color("&eVIP ");
            default -> "";
        };
    }

    private void updateTab(Player p) {
        int online = Bukkit.getOnlinePlayers().size();
        int previousPeak = plugin.getConfig().getInt("tab.peak-online", 0);
        int peak = Math.max(previousPeak, online);
        if (peak != previousPeak) {
            plugin.getConfig().set("tab.peak-online", peak);
            plugin.saveConfig();
        }
        String ip = plugin.getConfig().getString("tab.java-ip", "munchysmp.falixsrv.me");
        p.setPlayerListName(rankPrefix(p) + "§f" + p.getName() + " §8(" + p.getPing() + "ms)");
        p.setPlayerListHeaderFooter(
                MunchySMP.color("&f&lMUNCHYSMP\n&fJava IP: &a" + ip + "\n&7Online: &f" + online + " &8| &7Peak: &f" + peak),
                ""
        );
    }

    private String canonicalPluginCommand(String label) {
        String normalized = label.toLowerCase(Locale.ROOT);
        for (String name : plugin.getDescription().getCommands().keySet()) {
            if (name.equalsIgnoreCase(normalized)) return name.toLowerCase(Locale.ROOT);
            org.bukkit.command.PluginCommand registered = plugin.getCommand(name);
            if (registered != null && registered.getAliases().stream().anyMatch(alias -> alias.equalsIgnoreCase(normalized)))
                return name.toLowerCase(Locale.ROOT);
        }
        return null;
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPlayerCommandPermission(PlayerCommandPreprocessEvent event) {
        String message = event.getMessage();
        if (message.length() < 2) return;
        String label = message.substring(1).split("\\s+", 2)[0];
        int namespace = label.indexOf(':');
        if (namespace >= 0) label = label.substring(namespace + 1);
        String commandName = canonicalPluginCommand(label);
        if (commandName == null || isOwnerOrDev(event.getPlayer())) return;
        String key = "players." + event.getPlayer().getUniqueId() + ".command." + commandName;
        if (!staffPermissions.contains(key)) return;
        if (!staffPermissions.getBoolean(key)) {
            event.setCancelled(true);
            event.getPlayer().sendMessage("§cYou do not have permission to use /" + commandName + ".");
            return;
        }
        UUID playerId = event.getPlayer().getUniqueId();
        staffPermCommandBypass.put(playerId, commandName);
        Bukkit.getScheduler().runTask(plugin, () -> staffPermCommandBypass.remove(playerId, commandName));
    }

    @EventHandler public void onMaintenancePreLogin(AsyncPlayerPreLoginEvent event) {
        if (maintenanceEnabled && !maintenanceWhitelist.contains(event.getUniqueId())) {
            event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER,
                    "§cMunchySMP is currently in maintenance mode.\n§7Only whitelisted players can join right now.");
        }
    }

    private void saveMaintenance() {
        maintenanceData.set("enabled", maintenanceEnabled);
        save(maintenanceData, maintenanceFile);
    }

    
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void protectSpawnAndAfkPlayersFromPvp(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;

        Player attacker = null;
        if (event.getDamager() instanceof Player player) {
            attacker = player;
        } else if (event.getDamager() instanceof Projectile projectile) {
            ProjectileSource shooter = projectile.getShooter();
            if (shooter instanceof Player player) attacker = player;
        }
        if (attacker == null || attacker.equals(victim)) return;

        // The Spawn world includes the AFK sanctuary; protect both direct hits
        // and player-fired projectiles so players cannot damage one another there.
        if (plugin.worlds().isSpawn(victim.getWorld())
                || plugin.worlds().isSpawn(attacker.getWorld())
                || insideAfkBubble(victim.getLocation())
                || insideAfkBubble(attacker.getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler public void onJoin(PlayerJoinEvent e) {
        Player joining = e.getPlayer();
        removeStaffModeItems(joining);
        applyRank(joining);
        recordClientAndConnection(joining);
        for (UUID hiddenId : vanished) {
            Player hidden = Bukkit.getPlayer(hiddenId);
            if (hidden != null && hidden != joining) joining.hidePlayer(plugin, hidden);
        }
        if (vanished.contains(joining.getUniqueId())) for (Player viewer : Bukkit.getOnlinePlayers()) if (viewer != joining) viewer.hidePlayer(plugin, joining);
        CrateManager.migrateLegacyKeys(plugin, joining);
        updateScoreboard(joining);
    }

    private void removeStaffModeItems(Player player) {
        for (int slot = 0; slot < player.getInventory().getSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (stack == null || !stack.hasItemMeta() || !stack.getItemMeta().hasDisplayName()) continue;
            String name = ChatColor.stripColor(stack.getItemMeta().getDisplayName());
            if (name.equalsIgnoreCase("Player Teleport") || name.equalsIgnoreCase("Staff Tools")) player.getInventory().setItem(slot, null);
        }
    }

    private void recordClientAndConnection(Player player) {
        String id = player.getUniqueId().toString();
        String brand = readClientField(player, "getClientBrandName");
        String mods = readClientField(player, "getClientModList");
        if (brand == null || brand.isBlank()) brand = "Not reported";
        if (mods == null || mods.isBlank()) mods = "Not provided by client/server API";
        if (mods.length() > 3000) mods = mods.substring(0, 3000) + "...";
        long now = System.currentTimeMillis();
        clientLog.set(id + ".name", player.getName());
        clientLog.set(id + ".brand", brand);
        clientLog.set(id + ".mods", mods);
        clientLog.set(id + ".last-seen", now);
        save(clientLog, clientLogFile);

        String ip = "Unavailable";
        try {
            if (player.getAddress() != null && player.getAddress().getAddress() != null)
                ip = player.getAddress().getAddress().getHostAddress();
        } catch (Exception ignored) { }
        connectionLog.set(id + ".name", player.getName());
        connectionLog.set(id + ".ip", ip);
        connectionLog.set(id + ".last-seen", now);
        save(connectionLog, connectionLogFile);
        plugin.getLogger().info("Player login audit: " + player.getName()
                + " | client=" + brand + " | mods=" + mods + " | ip=" + ip);
    }

    private String readClientField(Player player, String methodName) {
        try {
            Object value = player.getClass().getMethod(methodName).invoke(player);
            return value == null ? "" : String.valueOf(value);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return "";
        }
    }

    private static final long KEYALL_INTERVAL_MS = 3_600_000L;

    private void ensureGlobalKeyallTimer() {
        if (hourlyData.getLong("global-next", 0L) <= 0L) {
            hourlyData.set("global-next", System.currentTimeMillis() + KEYALL_INTERVAL_MS);
            save(hourlyData, hourlyFile);
        }
    }

    private void runGlobalKeyall() {
        long now = System.currentTimeMillis();
        long next = hourlyData.getLong("global-next", now + KEYALL_INTERVAL_MS);
        if (now < next) return;

        for (Player online : Bukkit.getOnlinePlayers()) {
            CrateManager.addKey(plugin, online.getUniqueId(), "common", 1);
            online.sendMessage(plugin.message("&aHourly Keyall! You received 1 Common Key."));
        }
        hourlyData.set("global-next", now + KEYALL_INTERVAL_MS);
        save(hourlyData, hourlyFile);
    }

    private String keyallCountdown() {
        long remaining = Math.max(0L, hourlyData.getLong("global-next", System.currentTimeMillis() + KEYALL_INTERVAL_MS) - System.currentTimeMillis());
        long seconds = (remaining + 999L) / 1000L;
        long hours = seconds / 3600L;
        long minutes = (seconds % 3600L) / 60L;
        long secs = seconds % 60L;
        return hours > 0
                ? String.format(Locale.US, "%dh %02dm %02ds", hours, minutes, secs)
                : String.format(Locale.US, "%dm %02ds", minutes, secs);
    }
    private String currentRegion(Player player) {
        return "EU-West";
    }

    private void updateScoreboard(Player p) {
        Scoreboard board = scoreboards.computeIfAbsent(p.getUniqueId(), id -> Bukkit.getScoreboardManager().getNewScoreboard());
        Objective objective = board.getObjective("munchy");
        if (objective == null) objective = board.registerNewObjective("munchy", Criteria.DUMMY, MunchySMP.color("&5&lMUNCHYSMP"));
        objective.setDisplaySlot(DisplaySlot.SIDEBAR);
        objective.numberFormat(NumberFormat.blank());
        for (String old : new HashSet<>(board.getEntries())) board.resetScores(old);
        int kills=p.getStatistic(Statistic.PLAYER_KILLS), deaths=p.getStatistic(Statistic.DEATHS);
        long ticks=p.getStatistic(Statistic.PLAY_ONE_MINUTE), minutes=ticks/1200;
        String playtime=String.format(Locale.US,"%dh %02dm",minutes/60,minutes%60);
        String rankAndName = rankPrefix(p) + "§f" + p.getName();
        objective.getScore(rankAndName).setScore(13);
        objective.getScore("§a$ §fMoney: §a"+plugin.money(plugin.economy().balance(p))).setScore(12);
        objective.getScore("§d✦ §fShards: §d"+MunchySMP.compactNumber(currentShards(p))).setScore(11);
        objective.getScore("§b⚔ §fKills: §b"+kills).setScore(10);
        objective.getScore("§c☠ §fDeaths: §c"+deaths).setScore(9);
        objective.getScore("§e🔑 §fKeyall: §e"+keyallCountdown()).setScore(8);
        objective.getScore("§6◷ §fPlaytime: §6"+playtime).setScore(7);
        objective.getScore("§bPing: §f"+p.getPing()+"ms").setScore(6);
        objective.getScore("§bRegion: §f"+currentRegion(p)).setScore(5);

        Objective oldMoneyBelow = board.getObjective("moneytag");
        if (oldMoneyBelow != null) oldMoneyBelow.unregister();
        for (Player online : Bukkit.getOnlinePlayers()) {
            String teamId = "p" + online.getUniqueId().toString().replace("-", "").substring(0, 15);
            Team team = board.getTeam(teamId);
            if (team == null) team = board.registerNewTeam(teamId);
            team.setPrefix(rankPrefix(online));
            double balance = plugin.economy().balance(online);
            team.setSuffix(" §a$" + MunchySMP.compactNumber(balance));
            if (!team.hasEntry(online.getName())) team.addEntry(online.getName());
        }
        p.setScoreboard(board);
    }

    private boolean afkCommand(CommandSender sender, String[] args) {
        if (!(sender instanceof Player p)) { sender.sendMessage(plugin.message("&cPlayers only.")); return true; }
        String sub = args.length == 0 ? "go" : args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("go")) {
            World world = Bukkit.getWorld(plugin.getConfig().getString("afk-spawn.world", ""));
            Location dest;
            if (world == null || !plugin.worlds().isSpawn(world)) {
                dest = plugin.worlds().spawnWorld().getSpawnLocation();
                p.sendMessage(plugin.message("&eYour AFK location needs to be reset in the Spawn world. An AFK spot in Spawn will be used for now."));
            } else {
                dest = new Location(world, plugin.getConfig().getDouble("afk-spawn.x"), plugin.getConfig().getDouble("afk-spawn.y"), plugin.getConfig().getDouble("afk-spawn.z"), (float)plugin.getConfig().getDouble("afk-spawn.yaw"), (float)plugin.getConfig().getDouble("afk-spawn.pitch"));
            }
            afk.add(p.getUniqueId()); resetAfkTimer(p.getUniqueId().toString());
            p.teleportAsync(dest).thenAccept(ok -> Bukkit.getScheduler().runTask(plugin, () -> { if (ok && p.isOnline()) p.sendMessage(plugin.message("&dYou are now AFK. Stay inside the reward area to earn shards.")); }));
            return true;
        }
        if (sub.equals("off")) { afk.remove(p.getUniqueId()); resetAfkTimer(p.getUniqueId().toString()); p.sendMessage(plugin.message("&eAFK mode disabled.")); return true; }
        if (sub.equals("clear")) {
            if (!allowed(sender, "munchysmp.admin")) return true;
            String worldName = plugin.getConfig().getString("afk-spawn.world", "");
            World afkWorld = Bukkit.getWorld(worldName);
            if (afkWorld != null && plugin.worlds().isSpawn(afkWorld)
                    && plugin.getConfig().contains("afk-spawn.x")
                    && plugin.getConfig().contains("afk-spawn.y")
                    && plugin.getConfig().contains("afk-spawn.z")) {
                int x0 = plugin.getConfig().getInt("afk-spawn.x");
                int y0 = plugin.getConfig().getInt("afk-spawn.y");
                int z0 = plugin.getConfig().getInt("afk-spawn.z");
                Location safeExit = plugin.worlds().spawnWorld().getSpawnLocation();

                // Remove the complete generated sanctuary footprint, including the outer ring,
                // bridges, waterfalls, crystal spires, hanging fragments and glass bubble.
                for (int x = -27; x <= 27; x++) {
                    for (int z = -27; z <= 27; z++) {
                        if (x*x + z*z > 27*27) continue;
                        for (int y = -16; y <= 20; y++) {
                            afkWorld.getBlockAt(x0+x, y0+y, z0+z).setType(Material.AIR, false);
                        }
                    }
                }

                // Move anyone standing in the old sanctuary safely back to Spawn.
                for (Player online : Bukkit.getOnlinePlayers()) {
                    Location at = online.getLocation();
                    if (at.getWorld() == afkWorld
                            && Math.abs(at.getBlockX()-x0) <= 27
                            && Math.abs(at.getBlockZ()-z0) <= 27
                            && at.getBlockY() >= y0-16 && at.getBlockY() <= y0+20
                            && Math.pow(at.getBlockX()-x0, 2) + Math.pow(at.getBlockZ()-z0, 2) <= 27*27) {
                        afk.remove(online.getUniqueId());
                        resetAfkTimer(online.getUniqueId().toString());
                        online.teleportAsync(safeExit);
                    }
                }
            }

            // Clear both the reward-region settings and the saved /afkset teleport point.
            plugin.getConfig().set("afk-area", null);
            plugin.getConfig().set("afk-spawn", null);
            plugin.saveConfig();
            p.sendMessage(plugin.message("&aThe old AFK sanctuary has been cleared and its /afkset teleport location has been reset. Use /afkset to choose a new location."));
            return true;
        }
        if (sub.equals("build")) {
            if (!allowed(sender, "munchysmp.admin")) return true;
            World world = Bukkit.getWorld(plugin.getConfig().getString("afk-spawn.world", ""));
            if (world == null || !plugin.worlds().isSpawn(world)) {
                p.sendMessage(plugin.message("&cSet the AFK teleport point in Spawn first using /afkset."));
                return true;
            }
            Location center = new Location(world,
                    plugin.getConfig().getDouble("afk-spawn.x"),
                    plugin.getConfig().getDouble("afk-spawn.y"),
                    plugin.getConfig().getDouble("afk-spawn.z"));
            buildAfkBubble(center);
            plugin.getConfig().set("afk-area.bubble-enabled", true);
            plugin.getConfig().set("afk-area.bubble-radius", 13);
            plugin.saveConfig();
            p.sendMessage(plugin.message("&aFloating crystal AFK sanctuary built! Players are contained inside the opaque purple-and-black bubble and earn shards while inside it."));
            return true;
        }
        if (sub.equals("pos1") || sub.equals("pos2")) {
            if (!allowed(sender, "munchysmp.admin")) return true;
            Location l = p.getLocation();
            if (!plugin.worlds().isSpawn(l.getWorld())) { p.sendMessage(plugin.message("&cSet the AFK area inside the Spawn world. Use /spawn first.")); return true; }
            String key = "afk-area." + sub;
            plugin.getConfig().set(key + ".world", l.getWorld().getName());
            plugin.getConfig().set(key + ".x", l.getBlockX());
            plugin.getConfig().set(key + ".y", l.getBlockY());
            plugin.getConfig().set(key + ".z", l.getBlockZ());
            plugin.saveConfig();
            p.sendMessage(plugin.message("&aAFK area " + sub + " set at your location."));
            return true;
        }
        if (sub.equals("setarea")) {
            if (!allowed(sender, "munchysmp.admin")) return true;
            if (!plugin.getConfig().contains("afk-area.pos1.world") || !plugin.getConfig().contains("afk-area.pos2.world")) {
                p.sendMessage(plugin.message("&cSet both corners first with /afk pos1 and /afk pos2.")); return true;
            }
            String world1 = plugin.getConfig().getString("afk-area.pos1.world", "");
            String world2 = plugin.getConfig().getString("afk-area.pos2.world", "");
            if (!world1.equals(world2)) { p.sendMessage(plugin.message("&cBoth AFK corners must be in the same world.")); return true; }
            plugin.getConfig().set("afk-area.enabled", true); plugin.saveConfig(); p.sendMessage(plugin.message("&aAFK shard area enabled. Players can move anywhere inside it.")); return true;
        }
        if (sub.equals("cleararea")) {
            if (!allowed(sender, "munchysmp.admin")) return true;
            plugin.getConfig().set("afk-area", null); plugin.saveConfig();
            p.sendMessage(plugin.message("&cAFK shard area cleared.")); return true;
        }
        if (sub.equals("rate")) {
            if (!allowed(sender, "munchysmp.admin")) return true;
            if (args.length != 3) { p.sendMessage(plugin.message("&e/afk rate <shards> <minutes>")); return true; }
            try { int shards = Integer.parseInt(args[1]), minutes = Integer.parseInt(args[2]); if (shards < 1 || minutes < 1 || shards > 10000 || minutes > 1440) throw new NumberFormatException(); plugin.getConfig().set("afk-area.shards", shards); plugin.getConfig().set("afk-area.interval-seconds", minutes * 60); plugin.saveConfig(); p.sendMessage(plugin.message("&aAFK reward set to " + shards + " shards every " + minutes + " minutes.")); }
            catch (NumberFormatException ex) { p.sendMessage(plugin.message("&cUse positive whole numbers (maximum 10,000 shards and 1,440 minutes).")); }
            return true;
        }
        if (sub.equals("info")) { p.sendMessage(plugin.message("&eAFK bubble: &f" + (plugin.getConfig().getBoolean("afk-area.bubble-enabled", false) ? "built" : "not built") + "&e. Radius: &f" + plugin.getConfig().getInt("afk-area.bubble-radius", 13) + "&e blocks. Rewards: &f1-4 shards every minute by rank.")); return true; }
        if (!afk.add(p.getUniqueId())) afk.remove(p.getUniqueId());
        p.sendMessage("§dAFK mode " + (afk.contains(p.getUniqueId()) ? "§aenabled" : "§cdisabled")); updateScoreboard(p); return true;
    }

    private long afkRate(Player p) {
        String rank = ranks.getOrDefault(p.getUniqueId(), "default").toLowerCase(Locale.ROOT);
        return switch (rank) {
            case "owner", "dev", "pig+" -> 4L;
            case "pig", "media", "media+" -> 3L;
            case "vip", "elite", "prime" -> 2L;
            default -> 1L;
        };
    }

    private Location afkBubbleCenter() {
        World world = Bukkit.getWorld(plugin.getConfig().getString("afk-spawn.world", ""));
        if (world == null || !plugin.worlds().isSpawn(world)) return null;
        return new Location(world,
                plugin.getConfig().getDouble("afk-spawn.x"),
                plugin.getConfig().getDouble("afk-spawn.y") + 6.0,
                plugin.getConfig().getDouble("afk-spawn.z"));
    }

    private boolean insideAfkBubble(Location location) {
        if (!plugin.getConfig().getBoolean("afk-area.bubble-enabled", false)) return false;
        Location center = afkBubbleCenter();
        if (center == null || location.getWorld() != center.getWorld()) return false;

        // Rewards and containment follow the actual flat sanctuary floor, not a sphere
        // around the bubble's elevated centre. This includes the full walkable platform.
        double x = plugin.getConfig().getDouble("afk-spawn.x");
        double z = plugin.getConfig().getDouble("afk-spawn.z");
        double baseY = plugin.getConfig().getDouble("afk-spawn.y");
        double dx = location.getX() - x;
        double dz = location.getZ() - z;
        double radius = 11.5;
        double y = location.getY();
        return dx * dx + dz * dz <= radius * radius
                && y >= baseY - 1.0 && y <= baseY + 14.0;
    }

    private void buildAfkBubble(Location spawn) {
        World world = spawn.getWorld();
        int x0 = spawn.getBlockX(), y0 = spawn.getBlockY(), z0 = spawn.getBlockZ();
        double cy = y0 + 6.0;
        int radius = 13;

        // Clear the inside of the dedicated AFK bubble and place its transparent shell.
        for (int x = -radius; x <= radius; x++) {
            for (int y = -radius; y <= radius; y++) {
                for (int z = -radius; z <= radius; z++) {
                    double distance = Math.sqrt(x*x + (y-6.0)*(y-6.0) + z*z);
                    if (distance > radius + 0.5) continue;
                    Block block = world.getBlockAt(x0+x, y0+y, z0+z);
                    if (distance >= radius - 0.55) {
                        // Opaque purple/black checker shell: completely blocks the outside view.
                        Material shell = ((x + y + z) & 1) == 0
                                ? Material.PURPLE_CONCRETE : Material.BLACK_CONCRETE;
                        block.setType(shell, false);
                    } else if (distance < radius - 1.0) {
                        block.setType(Material.AIR, false);
                    }
                }
            }
        }

        // One continuous, level floor across the entire walkable interior.
        // The outer dark ring and lighting are flush with the quartz surface.
        for (int x = -11; x <= 11; x++) {
            for (int z = -11; z <= 11; z++) {
                double d = Math.sqrt(x*x + z*z);
                if (d > 11.0) continue;
                Material floor = d >= 9.75 ? Material.POLISHED_BLACKSTONE
                        : (d >= 7.0 && d <= 7.8 ? Material.SEA_LANTERN : Material.QUARTZ_BLOCK);
                world.getBlockAt(x0+x, y0-1, z0+z).setType(floor, false);
                // Keep the walking surface clear and even, including over old terrain.
                Block aboveFloor = world.getBlockAt(x0+x, y0, z0+z);
                if (aboveFloor.getType() != Material.PURPLE_CONCRETE
                        && aboveFloor.getType() != Material.BLACK_CONCRETE) {
                    aboveFloor.setType(Material.AIR, false);
                }
            }
        }

        // Tapered floating-island underside.
        for (int layer = 1; layer <= 7; layer++) {
            int layerRadius = Math.max(2, 8 - layer);
            for (int x = -layerRadius; x <= layerRadius; x++) {
                for (int z = -layerRadius; z <= layerRadius; z++) {
                    if (x*x + z*z > layerRadius*layerRadius) continue;
                    Material rock = layer == 1 ? Material.DIRT : Material.STONE;
                    if (layer == 1 && x*x + z*z > (layerRadius-2)*(layerRadius-2)) rock = Material.GRASS_BLOCK;
                    world.getBlockAt(x0+x, y0-1-layer, z0+z).setType(rock, false);
                }
            }
        }

        // Four amethyst crystal pylons and a glowing centre marker.
        int[][] pylons = {{-6,-6},{-6,6},{6,-6},{6,6}};
        for (int[] pos : pylons) {
            for (int h = 0; h < 4; h++)
                world.getBlockAt(x0+pos[0], y0+h, z0+pos[1]).setType(h == 3 ? Material.AMETHYST_BLOCK : Material.POLISHED_DEEPSLATE, false);
            world.getBlockAt(x0+pos[0], y0+4, z0+pos[1]).setType(Material.SEA_LANTERN, false);
        }
        world.getBlockAt(x0, y0-1, z0).setType(Material.AMETHYST_BLOCK, false);
        world.getBlockAt(x0, y0, z0).setType(Material.SEA_LANTERN, false);
        world.getBlockAt(x0, y0+1, z0).setType(Material.AMETHYST_BLOCK, false);
        world.getBlockAt(x0, y0+2, z0).setType(Material.AMETHYST_BLOCK, false);

        // Grand exterior: a wide circular sanctuary ring surrounding (but not replacing) the glass bubble.
        for (int x = -27; x <= 27; x++) {
            for (int z = -27; z <= 27; z++) {
                double d = Math.sqrt(x*x + z*z);
                if (d < 15.0 || d > 27.0) continue;
                Material deck = d > 25.5 ? Material.POLISHED_BLACKSTONE_BRICKS
                        : (d > 23.5 ? Material.QUARTZ_BLOCK
                        : (d > 22.2 && d < 23.2 ? Material.SEA_LANTERN
                        : Material.CALCITE));
                world.getBlockAt(x0+x, y0-1, z0+z).setType(deck, false);
                if (d > 25.5) world.getBlockAt(x0+x, y0, z0+z).setType(Material.POLISHED_BLACKSTONE, false);
            }
        }

        // Four radial bridges connect the bubble's base to the outer ring.
        for (int direction = 0; direction < 4; direction++) {
            for (int distance = 9; distance <= 24; distance++) {
                for (int width = -2; width <= 2; width++) {
                    int x = direction % 2 == 0 ? width : (direction == 1 ? distance : -distance);
                    int z = direction % 2 == 0 ? (direction == 0 ? distance : -distance) : width;
                    world.getBlockAt(x0+x, y0-1, z0+z).setType(Math.abs(width) == 2 ? Material.POLISHED_BLACKSTONE : Material.QUARTZ_BLOCK, false);
                    if (width == 0 && distance % 3 == 0)
                        world.getBlockAt(x0+x, y0, z0+z).setType(Material.SEA_LANTERN, false);
                }
            }
        }

        // Waterfalls spill from four outer ledges into the void.
        int[][] falls = {{0,-25},{0,25},{-25,0},{25,0}};
        for (int[] pos : falls) {
            for (int width = -1; width <= 1; width++) {
                int x = pos[0] == 0 ? width : pos[0];
                int z = pos[1] == 0 ? width : pos[1];
                world.getBlockAt(x0+x, y0-1, z0+z).setType(Material.WATER, false);
                for (int drop = 0; drop <= 11; drop++)
                    world.getBlockAt(x0+x, y0-2-drop, z0+z).setType(Material.WATER, false);
                world.getBlockAt(x0+x, y0-14, z0+z).setType(Material.SEA_LANTERN, false);
            }
        }

        // Crystal spires around the outside frame the sanctuary.
        int[][] spires = {{0,-19},{0,19},{-19,0},{19,0},{-14,-14},{-14,14},{14,-14},{14,14}};
        for (int[] pos : spires) {
            int height = (Math.abs(pos[0]) + Math.abs(pos[1])) % 2 == 0 ? 7 : 5;
            for (int h = 0; h < height; h++) {
                Material crystal = h == height-1 ? Material.AMETHYST_BLOCK
                        : (h % 2 == 0 ? Material.POLISHED_DEEPSLATE : Material.CALCITE);
                world.getBlockAt(x0+pos[0], y0+h, z0+pos[1]).setType(crystal, false);
            }
            world.getBlockAt(x0+pos[0], y0+height, z0+pos[1]).setType(Material.SEA_LANTERN, false);
            world.getBlockAt(x0+pos[0], y0+height+1, z0+pos[1]).setType(Material.AMETHYST_CLUSTER, false);
        }

        // Small landscaped garden pockets with flowering azalea and warm lanterns.
        int[][] gardens = {{-20,-8},{-20,8},{20,-8},{20,8},{-8,-20},{8,-20},{-8,20},{8,20}};
        for (int[] pos : gardens) {
            world.getBlockAt(x0+pos[0], y0, z0+pos[1]).setType(Material.GRASS_BLOCK, false);
            world.getBlockAt(x0+pos[0], y0+1, z0+pos[1]).setType(Material.FLOWERING_AZALEA, false);
            world.getBlockAt(x0+pos[0]+1, y0-1, z0+pos[1]).setType(Material.MOSS_BLOCK, false);
            world.getBlockAt(x0+pos[0]-1, y0-1, z0+pos[1]).setType(Material.MOSS_BLOCK, false);
            world.getBlockAt(x0+pos[0], y0+1, z0+pos[1]+1).setType(Material.LANTERN, false);
        }

        // Hanging crystal fragments beneath the floating island add depth from below.
        int[][] shards = {{-10,-10},{-10,10},{10,-10},{10,10}};
        for (int[] pos : shards) {
            for (int h = 0; h < 4; h++) {
                int y = y0-8-h;
                world.getBlockAt(x0+pos[0], y, z0+pos[1]).setType(h == 3 ? Material.AMETHYST_BLOCK : Material.PURPUR_BLOCK, false);
            }
        }
    }

    // Protect the whole physical bubble, including its opaque shell, not just the
    // smaller player-reward radius.
    private boolean insideAfkBubbleProtection(Location location) {
        if (!plugin.getConfig().getBoolean("afk-area.bubble-enabled", false)) return false;
        Location center = afkBubbleCenter();
        if (center == null || location.getWorld() != center.getWorld()) return false;
        double radius = plugin.getConfig().getDouble("afk-area.bubble-radius", 13.0) + 1.0;
        return location.distanceSquared(center) <= radius * radius;
    }

    @EventHandler public void protectAfkBubbleBreak(BlockBreakEvent event) {
        if (insideAfkBubbleProtection(event.getBlock().getLocation().add(0.5, 0.5, 0.5))) {
            event.setCancelled(true);
            event.getPlayer().sendActionBar(net.kyori.adventure.text.Component.text("§cThe AFK sanctuary is protected."));
        }
    }

    @EventHandler public void protectAfkBubblePlace(BlockPlaceEvent event) {
        if (insideAfkBubbleProtection(event.getBlock().getLocation().add(0.5, 0.5, 0.5))) {
            event.setCancelled(true);
            event.getPlayer().sendActionBar(net.kyori.adventure.text.Component.text("§cThe AFK sanctuary is protected."));
        }
    }

    @EventHandler public void protectAfkBubbleBlockExplosion(org.bukkit.event.block.BlockExplodeEvent event) {
        if (insideAfkBubbleProtection(event.getBlock().getLocation())
                || event.blockList().stream().anyMatch(b -> insideAfkBubbleProtection(b.getLocation()))) {
            event.setCancelled(true);
        }
    }

    @EventHandler public void protectAfkBubbleEntityExplosion(org.bukkit.event.entity.EntityExplodeEvent event) {
        if (insideAfkBubbleProtection(event.getLocation())
                || event.blockList().stream().anyMatch(b -> insideAfkBubbleProtection(b.getLocation()))) {
            event.setCancelled(true);
        }
    }

    private void rewardAfkArea(Player p) {
        String id = p.getUniqueId().toString();
        // Reward is earned by standing anywhere on the actual AFK platform.
        if (p.isDead() || p.getGameMode() != GameMode.SURVIVAL
                || !insideAfkBubble(p.getLocation())) {
            resetAfkTimer(id);
            return;
        }

        long now = System.currentTimeMillis();
        if (!afkShardData.contains(id)) {
            afkShardData.set(id, now);
            save(afkShardData, afkShardFile);
        }
        long last = afkShardData.getLong(id, now);
        long elapsed = Math.max(0L, now - last);
        long remaining = Math.max(0L, 60L - elapsed / 1000L);
        p.sendActionBar(net.kyori.adventure.text.Component.text(
                "§dAFK Reward: §f" + remaining + "s §7| §d+" + afkRate(p) + " shards"));

        if (elapsed < 60_000L) return;

        long amount = afkRate(p);
        long balance = currentShards(p);
        setCurrentShards(p, balance + amount);
        afkShardData.set(id, now);
        save(afkShardData, afkShardFile);
        p.sendMessage(plugin.message("&dYou earned " + amount + " AFK shards! Total: " + MunchySMP.compactNumber(balance + amount)));
        updateScoreboard(p);
    }

    @EventHandler public void onBundleCraft(org.bukkit.event.inventory.PrepareItemCraftEvent event) {
        ItemStack result = event.getInventory().getResult();
        if (result != null && result.getType() == Material.BUNDLE) event.getInventory().setResult(null);
    }

    @EventHandler public void onBundleCraftClick(org.bukkit.event.inventory.CraftItemEvent event) {
        if (event.getRecipe() != null && event.getRecipe().getResult().getType() == Material.BUNDLE) {
            event.setCancelled(true);
            if (event.getWhoClicked() instanceof Player player) player.sendMessage(plugin.message("&cBundles are disabled."));
        }
    }

    private void removeBundles(Player player) {
        for (int slot = 0; slot < player.getInventory().getSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (stack != null && stack.getType() == Material.BUNDLE) {
                player.getInventory().setItem(slot, null);
                player.sendMessage(plugin.message("&cBundles are disabled and have been removed."));
            }
        }
        ItemStack offhand = player.getInventory().getItemInOffHand();
        if (offhand.getType() == Material.BUNDLE) {
            player.getInventory().setItemInOffHand(null);
            player.sendMessage(plugin.message("&cBundles are disabled and have been removed."));
        }
    }

    private void resetAfkTimer(String id) {
        if (afkShardData.contains(id)) {
            afkShardData.set(id, null);
            save(afkShardData, afkShardFile);
        }
    }

    @EventHandler public void onQuit(PlayerQuitEvent event) {
        // AFK time is earned only while online inside the configured region.
        resetAfkTimer(event.getPlayer().getUniqueId().toString());
        afk.remove(event.getPlayer().getUniqueId());
        movementFlagTimes.remove(event.getPlayer().getUniqueId());
        recentTeleport.remove(event.getPlayer().getUniqueId());
        susGuiTargets.remove(event.getPlayer().getUniqueId());
        scoreboards.remove(event.getPlayer().getUniqueId());
        org.bukkit.permissions.PermissionAttachment attachment = attachments.remove(event.getPlayer().getUniqueId());
        if (attachment != null) event.getPlayer().removeAttachment(attachment);
    }

    @EventHandler public void onPlayerDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        Bukkit.getScheduler().runTask(plugin, () -> updateScoreboard(player));
    }

    private Location readAfkCorner(String corner) {
        String path = "afk-area." + corner;
        World w = Bukkit.getWorld(plugin.getConfig().getString(path + ".world", ""));
        if (w == null) return null;
        return new Location(w, plugin.getConfig().getDouble(path + ".x"), plugin.getConfig().getDouble(path + ".y"), plugin.getConfig().getDouble(path + ".z"));
    }

    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String cmd=command.getName().toLowerCase(Locale.ROOT);
        switch (cmd) {
            case "nv" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("§cPlayers only."); return true; }
                if (p.hasPotionEffect(PotionEffectType.NIGHT_VISION)) {
                    p.removePotionEffect(PotionEffectType.NIGHT_VISION);
                    p.sendMessage("§cNight vision disabled.");
                } else {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, Integer.MAX_VALUE, 0, true, false, false));
                    p.sendMessage("§aInfinite night vision enabled. Use §f/nv §aagain to turn it off.");
                }
                return true;
            }
            case "fly" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("§cPlayers only."); return true; }
                if (!plugin.worlds().isSpawn(p.getWorld())) {
                    p.sendMessage("§cYou can only use /fly in the Spawn world.");
                    return true;
                }
                if (staffMode.getOrDefault(p.getUniqueId(), false)) {
                    p.sendMessage("§cDisable staff mode before changing Spawn flight.");
                    return true;
                }
                boolean enable = !p.getAllowFlight();
                if (enable) {
                    p.setAllowFlight(true);
                    p.setFlying(true);
                    p.sendMessage("§aSpawn flight enabled. Use §f/fly §aagain to turn it off.");
                } else {
                    p.setFlying(false);
                    p.setAllowFlight(false);
                    p.sendMessage("§cSpawn flight disabled.");
                }
                return true;
            }
            case "staffperms" -> {
                if (!isOwnerOrDev(sender)) { sender.sendMessage("§cOnly Owner and Dev can manage staff permissions."); return true; }
                if (!(sender instanceof Player p)) { sender.sendMessage("§cPlayers only."); return true; }
                openStaffPermsHome(p);
                return true;
            }
            case "maintenance" -> {
                if (!isOwnerOrDev(sender)) { sender.sendMessage("§cOnly Owner and Dev can manage maintenance mode."); return true; }
                if (args.length == 0 || args[0].equalsIgnoreCase("status")) {
                    sender.sendMessage("§eMaintenance mode: " + (maintenanceEnabled ? "§aON" : "§cOFF")
                            + " §7| Whitelisted players: §f" + maintenanceWhitelist.size());
                    sender.sendMessage("§7Use /maintenance <on|off|add <player>|remove <player>|list>");
                    return true;
                }
                String action = args[0].toLowerCase(Locale.ROOT);
                if (action.equals("on")) {
                    if (sender instanceof Player player) {
                        maintenanceWhitelist.add(player.getUniqueId());
                        maintenanceData.set("players." + player.getUniqueId(), player.getName());
                    }
                    maintenanceEnabled = true;
                    saveMaintenance();
                    for (Player online : Bukkit.getOnlinePlayers()) {
                        if (!maintenanceWhitelist.contains(online.getUniqueId())) {
                            online.kickPlayer("§cMunchySMP is now in maintenance mode.\n§7Please try again later.");
                        }
                    }
                    sender.sendMessage("§aMaintenance mode enabled. Only whitelisted players can join.");
                    return true;
                }
                if (action.equals("off")) {
                    maintenanceEnabled = false;
                    saveMaintenance();
                    sender.sendMessage("§aMaintenance mode disabled. Everyone can join again.");
                    return true;
                }
                if (action.equals("add") || action.equals("remove")) {
                    if (args.length != 2) { sender.sendMessage("§e/maintenance " + action + " <player>"); return true; }
                    OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
                    if (!target.isOnline() && !target.hasPlayedBefore()) {
                        sender.sendMessage("§cThat player has never joined this server, so their UUID is not known yet.");
                        return true;
                    }
                    UUID id = target.getUniqueId();
                    if (action.equals("add")) {
                        maintenanceWhitelist.add(id);
                        maintenanceData.set("players." + id, target.getName() == null ? args[1] : target.getName());
                        saveMaintenance();
                        sender.sendMessage("§aAdded " + args[1] + " to the maintenance whitelist.");
                    } else {
                        maintenanceWhitelist.remove(id);
                        maintenanceData.set("players." + id, null);
                        saveMaintenance();
                        sender.sendMessage("§aRemoved " + args[1] + " from the maintenance whitelist.");
                        Player online = Bukkit.getPlayer(id);
                        if (maintenanceEnabled && online != null) online.kickPlayer("§cYou were removed from the maintenance whitelist.");
                    }
                    return true;
                }
                if (action.equals("list")) {
                    sender.sendMessage("§eMaintenance whitelist (" + maintenanceWhitelist.size() + "):");
                    if (maintenanceWhitelist.isEmpty()) sender.sendMessage("§7No players added yet.");
                    for (UUID id : maintenanceWhitelist) {
                        String name = maintenanceData.getString("players." + id, id.toString());
                        sender.sendMessage("§f- " + name);
                    }
                    return true;
                }
                sender.sendMessage("§e/maintenance <on|off|add <player>|remove <player>|list|status>");
                return true;
            }
            case "remove" -> {
                if (!isOwnerOrDev(sender)) { sender.sendMessage("§cOnly Owner and Dev can remove crate keys."); return true; }
                if (args.length != 3 || !args[0].equalsIgnoreCase("keyall")) {
                    sender.sendMessage("§e/remove keyall <player> <crate>");
                    return true;
                }
                OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
                String tier = args[2].toLowerCase(Locale.ROOT).replace("_crate", "").replace("_key", "");
                if (!Set.of("common", "gold", "mythic", "amethyst").contains(tier)) {
                    sender.sendMessage("§cCrate must be common, gold, mythic, or amethyst.");
                    return true;
                }
                File crateFile = new File(plugin.getDataFolder(), "crate-keys.yml");
                YamlConfiguration crateData = YamlConfiguration.loadConfiguration(crateFile);
                String keyPath = target.getUniqueId() + "." + tier;
                int removed = crateData.getInt(keyPath, 0);
                crateData.set(keyPath, 0);
                save(crateData, crateFile);
                sender.sendMessage("§aRemoved " + removed + " " + tier + " crate key(s) from " + target.getName() + ".");
                return true;
            }
            case "setrank" -> {
                if (!allowedCommand(sender,cmd,"munchysmp.rank")) return true;
                if (args.length<2) { sender.sendMessage("§e/setrank <player> <owner|dev|sradmin|admin|srmod|mod|srhelper|helper|pig+|media+|pig|media|prime|elite|vip>"); return true; }
                OfflinePlayer target=Bukkit.getOfflinePlayer(args[0]); String rank=args[1].toLowerCase(Locale.ROOT);
                if (!Set.of("owner","dev","sradmin","admin","srmod","mod","srhelper","helper","pig+","media+","pig","media","prime","elite","vip").contains(rank)) { sender.sendMessage("§cUnknown rank."); return true; }
                ranks.put(target.getUniqueId(),rank); rankData.set(target.getUniqueId().toString(),rank); save(rankData,rankFile);
                if(target.isOnline()) applyRank(target.getPlayer()); sender.sendMessage("§aSet "+target.getName()+"'s rank to "+rank+"."); return true;
            }
            case "delrank" -> { if(!allowedCommand(sender,cmd,"munchysmp.rank"))return true; if(args.length!=1){sender.sendMessage("§e/delrank <player>");return true;} OfflinePlayer t=Bukkit.getOfflinePlayer(args[0]); ranks.remove(t.getUniqueId());rankData.set(t.getUniqueId().toString(),null);save(rankData,rankFile);if(t.isOnline())applyRank(t.getPlayer());sender.sendMessage("§aRank reset to default.");return true; }
            case "rank" -> { if(args.length==0 && sender instanceof Player p) args=new String[]{p.getName()}; if(args.length!=1){sender.sendMessage("§e/rank <player>");return true;} OfflinePlayer t=Bukkit.getOfflinePlayer(args[0]);sender.sendMessage("§e"+t.getName()+" rank: §f"+ranks.getOrDefault(t.getUniqueId(),"default"));return true; }
            case "ftp" -> {
                if (!allowedCommand(sender, cmd, "munchysmp.forcetpa")) return true;
                if (!(sender instanceof Player p)) { sender.sendMessage("§cPlayers only."); return true; }
                if (!staffMode.getOrDefault(p.getUniqueId(), false)) {
                    p.sendMessage("§cYou must enable /sfmode before using /ftp.");
                    return true;
                }
                if (args.length != 1) { p.sendMessage("§e/ftp <player>"); return true; }
                Player target = Bukkit.getPlayerExact(args[0]);
                if (target == null) { p.sendMessage("§cThat player is not online."); return true; }
                if (target.equals(p)) { p.sendMessage("§cYou are already at your location."); return true; }
                p.teleport(target);
                return true;
            }
            case "staffmode" -> {
                if(!allowedCommand(sender,cmd,"munchysmp.staff"))return true;
                if(!(sender instanceof Player p))return true;
                boolean on=!staffMode.getOrDefault(p.getUniqueId(),false);
                staffMode.put(p.getUniqueId(),on);
                if (on) {
                    vanished.add(p.getUniqueId());
                    for (Player viewer : Bukkit.getOnlinePlayers()) if (viewer != p) viewer.hidePlayer(plugin,p);
                    p.setAllowFlight(true); p.setFlying(true);
                    p.sendMessage("§dStaff mode §aenabled §7— you are now invisible to other players.");
                } else {
                    vanished.remove(p.getUniqueId());
                    for (Player viewer : Bukkit.getOnlinePlayers()) if (viewer != p) viewer.showPlayer(plugin,p);
                    p.setAllowFlight(p.getGameMode()==GameMode.CREATIVE||p.getGameMode()==GameMode.SPECTATOR);
                    if (!p.getAllowFlight()) p.setFlying(false);
                    p.sendMessage("§dStaff mode §cdisabled §7— you are visible again.");
                }
                return true;
            }
            case "vanish" -> { if(!allowedCommand(sender,cmd,"munchysmp.staff"))return true;if(!(sender instanceof Player p))return true;boolean hide=vanished.add(p.getUniqueId());if(!hide)vanished.remove(p.getUniqueId());for(Player viewer:Bukkit.getOnlinePlayers())if(viewer!=p){if(hide)viewer.hidePlayer(plugin,p);else viewer.showPlayer(plugin,p);}p.sendMessage("§dVanish "+(hide?"§aenabled":"§cdisabled"));return true; }
            case "freeze" -> { if(!allowedCommand(sender,cmd,"munchysmp.mod"))return true;if(args.length!=1){sender.sendMessage("§e/freeze <player>");return true;}Player t=Bukkit.getPlayerExact(args[0]);if(t==null){sender.sendMessage("§cPlayer not online.");return true;}frozen.add(t.getUniqueId());t.sendMessage("§cYou have been frozen by staff. Do not disconnect.");sender.sendMessage("§aFroze "+t.getName());return true; }
            case "unfreeze" -> { if(!allowedCommand(sender,cmd,"munchysmp.mod"))return true;if(args.length!=1)return true;Player t=Bukkit.getPlayerExact(args[0]);if(t!=null){frozen.remove(t.getUniqueId());t.sendMessage("§aYou have been unfrozen.");}return true; }
            case "sus" -> { if(!allowedCommand(sender,cmd,"munchysmp.admin"))return true;if(args.length==0){if(sender instanceof Player staff)openSusGui(staff);else{sender.sendMessage("§dSuspicious players:");if(suspicious.isEmpty())sender.sendMessage("§7No players flagged.");for(var entry:suspicious.entrySet()){OfflinePlayer target=Bukkit.getOfflinePlayer(entry.getKey());sender.sendMessage("§e- "+target.getName()+" §7("+entry.getValue().size()+" flags)");}}return true;}if(args[0].equalsIgnoreCase("clear")&&args.length>1){OfflinePlayer target=Bukkit.getOfflinePlayer(args[1]);suspicious.remove(target.getUniqueId());susData.set(target.getUniqueId().toString(),null);save(susData,susFile);sender.sendMessage("§aCleared flags.");return true;}if(args[0].equalsIgnoreCase("tp")&&args.length>1){OfflinePlayer target=Bukkit.getOfflinePlayer(args[1]);if(sender instanceof Player p&&target.isOnline())p.teleport(target.getPlayer());else sender.sendMessage("§cPlayer is not online or you are console.");return true;}if(args[0].equalsIgnoreCase("review")&&args.length>1){OfflinePlayer target=Bukkit.getOfflinePlayer(args[1]);List<String> flags=suspicious.computeIfAbsent(target.getUniqueId(),k->new ArrayList<>());flags.add(System.currentTimeMillis()+": Reviewed by "+sender.getName());susData.set(target.getUniqueId().toString(),flags);save(susData,susFile);sender.sendMessage("§aMarked "+target.getName()+" as reviewed.");return true;}OfflinePlayer target=Bukkit.getOfflinePlayer(args[0]);sender.sendMessage("§dFlags for "+target.getName()+":");for(String flag:suspicious.getOrDefault(target.getUniqueId(),List.of()))sender.sendMessage("§7- "+flag);return true; }
            case "clientinfo" -> {
                if(!allowedCommand(sender,cmd,"munchysmp.mod")) return true;
                if(args.length!=1){sender.sendMessage("§e/clientinfo <player>");return true;}
                OfflinePlayer target=Bukkit.getOfflinePlayer(args[0]); String id=target.getUniqueId().toString();
                sender.sendMessage("§dClient information for §f"+target.getName());
                sender.sendMessage("§7Brand: §f"+clientLog.getString(id+".brand","No login record"));
                sender.sendMessage("§7Reported mods: §f"+clientLog.getString(id+".mods","Not available"));
                sender.sendMessage("§8Client-reported details can be hidden or spoofed.");
                return true;
            }
            case "ipban" -> {
                if(!allowedCommand(sender,cmd,"munchysmp.mod")) return true;
                if(args.length<1){sender.sendMessage("§e/ipban <player> [reason]");return true;}
                OfflinePlayer target=Bukkit.getOfflinePlayer(args[0]);
                if (isProtectedRank(target.getUniqueId())) { sender.sendMessage("§cOwner and Dev accounts cannot be IP-banned."); return true; }
                String id=target.getUniqueId().toString();
                String ip=connectionLog.getString(id+".ip","");
                if(ip.isBlank()||ip.equalsIgnoreCase("Unavailable")){sender.sendMessage("§cNo recorded IP for that player.");return true;}
                String reason=args.length>1?String.join(" ",Arrays.copyOfRange(args,1,args.length)):"Banned by staff";
                Bukkit.getBanList(BanList.Type.IP).addBan(ip,reason,null,sender.getName());
                Player online=Bukkit.getPlayer(target.getUniqueId());
                if(online!=null)online.kickPlayer("§cYour IP has been banned: "+reason);
                List<String> history=punishments.getStringList("history."+id);
                history.add("IPBAN "+ip+" by "+sender.getName()+": "+reason);
                punishments.set("history."+id,history);save(punishments,punishmentFile);
                sender.sendMessage("§aIP-banned "+target.getName()+" using last recorded IP "+ip+".");
                return true;
            }
            case "ban", "tempban", "kick", "mute", "tempmute", "unban", "unmute", "warn", "history" -> { if(!allowedCommand(sender,cmd,"munchysmp.mod"))return true;return punishment(sender,cmd,args); }
            case "staffchat" -> { if(!allowed(sender,"munchysmp.staff"))return true;if(args.length==0){sender.sendMessage("§e/staffchat <message>");return true;}String msg=String.join(" ",args);String line="§5[STAFF] §d"+sender.getName()+"§7: §f"+msg;for(Player p:Bukkit.getOnlinePlayers())if(p.hasPermission("munchysmp.staff")||p.isOp())p.sendMessage(line);return true; }
            case "invsee" -> { if(!allowed(sender,"munchysmp.mod"))return true;if(!(sender instanceof Player p)||args.length!=1)return true;Player t=Bukkit.getPlayerExact(args[0]);if(t==null){p.sendMessage("§cPlayer not online.");return true;}p.openInventory(t.getInventory());return true; }
            case "enderchest", "ec" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("§cPlayers only."); return true; }
                String rank = ranks.getOrDefault(p.getUniqueId(), "default");
                if (rank.equalsIgnoreCase("default") || rank.equalsIgnoreCase("member")) {
                    p.sendMessage(plugin.message("&cYou need a rank above Member to use /ec."));
                    return true;
                }
                if (args.length == 0) {
                    expandedEnderChests.open(p, p.getUniqueId());
                    return true;
                }
                if (!allowed(sender, "munchysmp.mod")) return true;
                Player target = Bukkit.getPlayerExact(args[0]);
                if (target == null) { p.sendMessage(plugin.message("&cPlayer not online.")); return true; }
                expandedEnderChests.open(p, target.getUniqueId());
                return true;
            }
            case "shop" -> { if(!(sender instanceof Player p))return true;openShop(p);return true; }
            case "blocks" -> { if(!(sender instanceof Player p))return true;openCategory(p,"Blocks");return true; }
            case "tabip" -> {
                if(!allowedCommand(sender,cmd,"munchysmp.owner"))return true;
                if(args.length!=1){sender.sendMessage("§e/tabip <java-server-ip>");return true;}
                String ip=args[0].trim();
                if(ip.isBlank()||ip.length()>100||ip.contains(" ")) {sender.sendMessage("§cEnter a valid Java server address.");return true;}
                plugin.getConfig().set("tab.java-ip",ip);plugin.saveConfig();
                for(Player online:Bukkit.getOnlinePlayers())updateTab(online);
                sender.sendMessage("§aTAB Java IP updated to §f"+ip);
                return true;
            }
            case "afk" -> { return afkCommand(sender, args); }
            case "afkset" -> { if (!allowed(sender, "munchysmp.admin")) return true; if (!(sender instanceof Player p)) return true; Location l=p.getLocation(); if (!plugin.worlds().isSpawn(l.getWorld())) { p.sendMessage(plugin.message("&cStand at the AFK spot in the Spawn world before using /afkset.")); return true; } plugin.getConfig().set("afk-spawn.world",l.getWorld().getName()); plugin.getConfig().set("afk-spawn.x",l.getX()); plugin.getConfig().set("afk-spawn.y",l.getY()); plugin.getConfig().set("afk-spawn.z",l.getZ()); plugin.getConfig().set("afk-spawn.yaw",l.getYaw()); plugin.getConfig().set("afk-spawn.pitch",l.getPitch()); plugin.saveConfig(); p.sendMessage(plugin.message("&aAFK teleport location set in Spawn.")); return true; }
            case "spawn" -> { if(!(sender instanceof Player p))return true;if(args.length>0&&args[0].equalsIgnoreCase("addshulker")){if(!allowed(sender,"munchysmp.admin"))return true;String tier=args.length>1?args[1]:"common";rewardShulkers.tag(p,tier);return true;}p.teleportAsync(plugin.worlds().spawnWorld().getSpawnLocation());p.sendMessage("§aTeleported to the Spawn world. Staff can tag a filled shulker with /spawn addshulker.");return true; }
            case "survival" -> { if(!(sender instanceof Player p))return true;p.teleportAsync(plugin.worlds().survivalWorld().getSpawnLocation());p.sendMessage("§aTeleported to the Survival world.");return true; }
            case "sharddrill" -> { if(!allowed(sender,"munchysmp.admin"))return true;if(!(sender instanceof Player p))return true;ItemStack drill=new ItemStack(Material.NETHERITE_PICKAXE);ItemMeta meta=drill.getItemMeta();meta.setDisplayName("§5Shard Drill");meta.setLore(List.of("§7Mines a 3x3 area", "§7Durability: 2500", "§dMunchySMP special tool"));meta.setUnbreakable(true);meta.getPersistentDataContainer().set(new NamespacedKey(plugin, "shard_drill_damage"), PersistentDataType.INTEGER, 0);meta.addEnchant(Enchantment.EFFICIENCY,5,true);meta.addEnchant(Enchantment.UNBREAKING,3,true);drill.setItemMeta(meta);p.getInventory().addItem(drill);p.sendMessage("§aShard Drill given.");return true; }
            default -> { return false; }
        }
    }

    private boolean isProtectedRank(UUID id) {
        String rank = ranks.getOrDefault(id, rankData.getString(id.toString(), "default"));
        return rank.equalsIgnoreCase("owner") || rank.equalsIgnoreCase("dev");
    }

    private boolean punishment(CommandSender sender, String cmd, String[] a) {
        if (a.length < 1) { sender.sendMessage("§e/" + cmd + " <player> [duration] [reason]"); return true; }
        String name = a[0];
        OfflinePlayer target = Bukkit.getOfflinePlayer(name);
        String path = target.getUniqueId().toString();
        if (Set.of("ban", "tempban", "kick", "mute", "tempmute", "warn").contains(cmd) && isProtectedRank(target.getUniqueId())) {
            sender.sendMessage("§cOwner and Dev accounts cannot be punished.");
            return true;
        }
        List<String> history = punishments.getStringList("history." + path);
        if (cmd.equals("history")) {
            sender.sendMessage("§ePunishment history for " + name);
            for (String line : history) sender.sendMessage("§7- " + line);
            return true;
        }
        if (cmd.equals("unban")) {
            Bukkit.getBanList(BanList.Type.NAME).pardon(name);
            history.add("UNBAN by " + sender.getName());
            punishments.set("history." + path, history); save(punishments, punishmentFile);
            sender.sendMessage("§aUnbanned " + name + "."); return true;
        }
        if (cmd.equals("unmute")) {
            mutedUntil.remove(target.getUniqueId()); punishments.set("muted-until." + path, null);
            history.add("UNMUTE by " + sender.getName()); punishments.set("history." + path, history); save(punishments, punishmentFile);
            sender.sendMessage("§aUnmuted " + name + "."); return true;
        }
        int reasonStart = 1; long expiry = Long.MAX_VALUE;
        if (cmd.equals("tempban") || cmd.equals("tempmute")) {
            if (a.length < 2) { sender.sendMessage("§e/" + cmd + " <player> <10m|2h|7d|1w> [reason]"); return true; }
            long duration = parseDurationMillis(a[1]);
            if (duration <= 0) { sender.sendMessage("§cInvalid duration. Use s, m, h, d or w (e.g. 30m, 2h, 7d)."); return true; }
            expiry = System.currentTimeMillis() + duration; reasonStart = 2;
        }
        String reason = a.length > reasonStart ? String.join(" ", Arrays.copyOfRange(a, reasonStart, a.length)) : "No reason specified";
        String record = cmd.toUpperCase(Locale.ROOT) + " by " + sender.getName() + ": " + reason + (expiry == Long.MAX_VALUE ? "" : " (until " + new Date(expiry) + ")");
        history.add(record); punishments.set("history." + path, history);
        Player online = Bukkit.getPlayerExact(name);
        switch (cmd) {
            case "kick" -> { if (online != null) online.kickPlayer("§cKicked: " + reason); }
            case "ban" -> {
                Bukkit.getBanList(BanList.Type.NAME).addBan(name, reason, null, sender.getName());
                if (online != null) online.kickPlayer("§cBanned: " + reason);
            }
            case "tempban" -> {
                Bukkit.getBanList(BanList.Type.NAME).addBan(name, reason, new Date(expiry), sender.getName());
                if (online != null) online.kickPlayer("§cTemporarily banned: " + reason);
            }
            case "mute", "tempmute" -> {
                mutedUntil.put(target.getUniqueId(), expiry);
                punishments.set("muted-until." + path, expiry);
                if (online != null) online.sendMessage("§cYou have been muted: " + reason);
            }
            case "warn" -> { if (online != null) online.sendMessage("§cWarning: " + reason); }
        }
        save(punishments, punishmentFile);
        sender.sendMessage("§aApplied " + cmd + " to " + name + "."); return true;
    }

    private long parseDurationMillis(String value) {
        if (value == null || value.length() < 2) return -1;
        try {
            long amount = Long.parseLong(value.substring(0, value.length() - 1));
            long unit = switch (Character.toLowerCase(value.charAt(value.length() - 1))) {
                case 's' -> 1000L; case 'm' -> 60_000L; case 'h' -> 3_600_000L;
                case 'd' -> 86_400_000L; case 'w' -> 604_800_000L; default -> -1L;
            };
            if (amount <= 0 || unit < 0 || amount > Long.MAX_VALUE / unit) return -1;
            return amount * unit;
        } catch (NumberFormatException ex) { return -1; }
    }

    private String normalizeChatWord(String input) {
        return input.toLowerCase(Locale.ROOT)
                .replace('0', 'o').replace('1', 'i').replace('3', 'e')
                .replace('4', 'a').replace('5', 's').replace('7', 't')
                .replaceAll("[^a-z]", "");
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onRacistWordFilter(AsyncPlayerChatEvent event) {
        if (event.isCancelled() || !plugin.getConfig().getBoolean("chat-filter.enabled", true)) return;
        List<String> blocked = plugin.getConfig().getStringList("chat-filter.blocked-words");
        if (blocked.isEmpty()) return;
        String[] tokens = event.getMessage().split("[^A-Za-z0-9]+");
        Set<String> normalizedTokens = new HashSet<>();
        for (String token : tokens) {
            String normalized = normalizeChatWord(token);
            if (!normalized.isEmpty()) normalizedTokens.add(normalized);
        }
        for (String word : blocked) {
            String normalized = normalizeChatWord(word);
            if (!normalized.isEmpty() && normalizedTokens.contains(normalized)) {
                event.setCancelled(true);
                event.getPlayer().sendMessage("§cYour message was blocked by the chat filter. Please keep chat respectful.");
                return;
            }
        }
    }

    @EventHandler public void onMutedChat(AsyncPlayerChatEvent event) {
        Long expiry = mutedUntil.get(event.getPlayer().getUniqueId());
        if (expiry == null) return;
        if (expiry != Long.MAX_VALUE && expiry <= System.currentTimeMillis()) {
            mutedUntil.remove(event.getPlayer().getUniqueId());
            punishments.set("muted-until." + event.getPlayer().getUniqueId(), null);
            save(punishments, punishmentFile); return;
        }
        event.setCancelled(true);
        event.getPlayer().sendMessage("§cYou are muted and cannot chat.");
    }

    private record ShopProduct(String id, Material material, long price, boolean shards, String display, Enchantment[] enchants, int[] levels, String special) {}
    private static final String SHOP_TITLE = MunchySMP.color("&5MunchySMP Shop");
    private String categoryTitle(String category) { return MunchySMP.color("&5Shop: &d" + category); }

    private void openShop(Player p) {
        Inventory inv = Bukkit.createInventory(null, 54, SHOP_TITLE);
        Material[] icons = {Material.TOTEM_OF_UNDYING, Material.REDSTONE, Material.BRICKS, Material.END_STONE, Material.NETHERRACK, Material.COOKED_BEEF, Material.AMETHYST_SHARD};
        String[] names = {"PvP", "Redstone", "Blocks", "End", "Nether", "Food", "Shards"};
        int[] slots = {20, 22, 24, 29, 31, 33, 40};
        for (int i=0;i<names.length;i++) inv.setItem(slots[i], item(icons[i], "&d&l"+names[i], "&7Click to browse this category"));
        inv.setItem(49,item(Material.GOLD_INGOT,"&aYour Balance","&a"+plugin.money(plugin.economy().balance(p)),"&dShards: &5"+MunchySMP.compactNumber(currentShards(p))));
        p.openInventory(inv);
    }

    private long currentShards(Player p) {
        YamlConfiguration latest = YamlConfiguration.loadConfiguration(shardFile);
        return latest.getLong(p.getUniqueId().toString(), 0);
    }
    private void setCurrentShards(Player p, long amount) {
        YamlConfiguration latest = YamlConfiguration.loadConfiguration(shardFile);
        latest.set(p.getUniqueId().toString(), Math.max(0, amount));
        save(latest, shardFile);
    }

    private List<ShopProduct> products(String category) {
        List<ShopProduct> out = new ArrayList<>();
        switch(category) {
            case "PvP" -> {
                add(out,"totem",Material.TOTEM_OF_UNDYING,750,false,"Totem of Undying");
                add(out,"pearls",Material.ENDER_PEARL,50,false,"Ender Pearl"); add(out,"gapple",Material.GOLDEN_APPLE,100,false,"Golden Apple");
                add(out,"obsidian",Material.OBSIDIAN,200,false,"Obsidian"); add(out,"crystal",Material.END_CRYSTAL,225,false,"End Crystal");
                add(out,"glowstone",Material.GLOWSTONE,50,false,"Glowstone"); add(out,"anchor",Material.RESPAWN_ANCHOR,250,false,"Respawn Anchor");
                add(out,"xp",Material.EXPERIENCE_BOTTLE,200,false,"Experience Bottle");
                out.add(gear("helmet",Material.DIAMOND_HELMET,150000,"Diamond Helmet",new Enchantment[]{Enchantment.PROTECTION,Enchantment.UNBREAKING,Enchantment.MENDING},new int[]{2,3,1},""));
                out.add(gear("chest",Material.DIAMOND_CHESTPLATE,150000,"Diamond Chestplate",new Enchantment[]{Enchantment.PROTECTION,Enchantment.UNBREAKING,Enchantment.MENDING},new int[]{2,3,1},""));
                out.add(gear("legs",Material.DIAMOND_LEGGINGS,150000,"Diamond Leggings",new Enchantment[]{Enchantment.BLAST_PROTECTION,Enchantment.UNBREAKING,Enchantment.MENDING},new int[]{2,3,1},""));
                out.add(gear("boots",Material.DIAMOND_BOOTS,150000,"Diamond Boots",new Enchantment[]{Enchantment.BLAST_PROTECTION,Enchantment.UNBREAKING,Enchantment.MENDING},new int[]{2,3,1},""));
                out.add(gear("sword",Material.DIAMOND_SWORD,200000,"Diamond Sword",new Enchantment[]{Enchantment.SHARPNESS,Enchantment.KNOCKBACK,Enchantment.UNBREAKING,Enchantment.MENDING,Enchantment.LOOTING},new int[]{5,1,3,1,3},""));
                out.add(gear("pick",Material.DIAMOND_PICKAXE,200000,"Diamond Pickaxe",new Enchantment[]{Enchantment.SILK_TOUCH,Enchantment.EFFICIENCY,Enchantment.UNBREAKING,Enchantment.MENDING},new int[]{1,4,3,1},""));
                out.add(gear("shovel",Material.DIAMOND_SHOVEL,200000,"Diamond Shovel",new Enchantment[]{Enchantment.EFFICIENCY,Enchantment.UNBREAKING,Enchantment.MENDING},new int[]{4,3,1},""));
                out.add(gear("axe",Material.DIAMOND_AXE,200000,"Diamond Axe",new Enchantment[]{Enchantment.EFFICIENCY,Enchantment.UNBREAKING,Enchantment.MENDING},new int[]{4,3,1},""));
            }
            case "Redstone" -> {
                add(out,"redstone",Material.REDSTONE,100,false,"Redstone Dust"); add(out,"redstone_block",Material.REDSTONE_BLOCK,1000,false,"Redstone Block");
                add(out,"redstone_torch",Material.REDSTONE_TORCH,600,false,"Redstone Torch"); add(out,"repeater",Material.REPEATER,300,false,"Repeater");
                add(out,"comparator",Material.COMPARATOR,350,false,"Comparator"); add(out,"observer",Material.OBSERVER,600,false,"Observer");
                add(out,"piston",Material.PISTON,600,false,"Piston"); add(out,"sticky_piston",Material.STICKY_PISTON,600,false,"Sticky Piston");
                add(out,"dispenser",Material.DISPENSER,1000,false,"Dispenser"); add(out,"dropper",Material.DROPPER,1000,false,"Dropper");
                add(out,"hopper",Material.HOPPER,1500,false,"Hopper"); add(out,"crafter",Material.CRAFTER,2000,false,"Crafter");
                add(out,"lever",Material.LEVER,40,false,"Lever"); add(out,"target",Material.TARGET,700,false,"Target Block");
                add(out,"lamp",Material.REDSTONE_LAMP,700,false,"Redstone Lamp"); add(out,"note",Material.NOTE_BLOCK,400,false,"Note Block");
                add(out,"slime",Material.SLIME_BLOCK,1600,false,"Slime Block"); add(out,"honey",Material.HONEY_BLOCK,2200,false,"Honey Block");
                add(out,"rail",Material.RAIL,400,false,"Rail"); add(out,"powered_rail",Material.POWERED_RAIL,400,false,"Powered Rail");
                add(out,"detector_rail",Material.DETECTOR_RAIL,400,false,"Detector Rail"); add(out,"activator_rail",Material.ACTIVATOR_RAIL,400,false,"Activator Rail");
                add(out,"chest",Material.CHEST,1000,false,"Chest");
            }
            case "End" -> { add(out,"ender_chest",Material.ENDER_CHEST,600,false,"Ender Chest"); add(out,"end_stone",Material.END_STONE,8,false,"End Stone"); add(out,"dragon_breath",Material.DRAGON_BREATH,500,false,"Dragon's Breath"); add(out,"end_rod",Material.END_ROD,50,false,"End Rod"); add(out,"chorus",Material.CHORUS_FRUIT,15,false,"Chorus Fruit"); add(out,"popped_chorus",Material.POPPED_CHORUS_FRUIT,20,false,"Popped Chorus Fruit"); add(out,"shulker_shell",Material.SHULKER_SHELL,500,false,"Shulker Shell"); add(out,"shulker_box",Material.SHULKER_BOX,1500,false,"Shulker Box"); }
            case "Nether" -> { add(out,"blaze_rod",Material.BLAZE_ROD,150,false,"Blaze Rod"); add(out,"nether_wart",Material.NETHER_WART,30,false,"Nether Wart"); add(out,"glowstone_dust",Material.GLOWSTONE_DUST,14,false,"Glowstone Dust"); add(out,"magma_cream",Material.MAGMA_CREAM,40,false,"Magma Cream"); add(out,"ghast_tear",Material.GHAST_TEAR,300,false,"Ghast Tear"); add(out,"quartz",Material.QUARTZ,15,false,"Nether Quartz"); add(out,"soul_sand",Material.SOUL_SAND,100,false,"Soul Sand"); add(out,"magma_block",Material.MAGMA_BLOCK,15,false,"Magma Block"); add(out,"crying_obsidian",Material.CRYING_OBSIDIAN,100,false,"Crying Obsidian"); }
            case "Food" -> { add(out,"potato",Material.POTATO,5,false,"Potato"); add(out,"berries",Material.SWEET_BERRIES,15,false,"Sweet Berries"); add(out,"melon",Material.MELON_SLICE,3,false,"Melon Slice"); add(out,"carrot",Material.CARROT,5,false,"Carrot"); add(out,"apple",Material.APPLE,10,false,"Apple"); add(out,"chicken",Material.COOKED_CHICKEN,12,false,"Cooked Chicken"); add(out,"beef",Material.COOKED_BEEF,20,false,"Cooked Beef"); add(out,"golden_carrot",Material.GOLDEN_CARROT,50,false,"Golden Carrot"); }
            case "Blocks" -> {
                add(out,"stone_bricks",Material.STONE_BRICKS,250,false,"Stone Bricks");
                add(out,"polished_andesite",Material.POLISHED_ANDESITE,300,false,"Polished Andesite");
                add(out,"polished_diorite",Material.POLISHED_DIORITE,300,false,"Polished Diorite");
                add(out,"smooth_stone",Material.SMOOTH_STONE,350,false,"Smooth Stone");
                add(out,"quartz_block",Material.QUARTZ_BLOCK,900,false,"Quartz Block");
                add(out,"quartz_pillar",Material.QUARTZ_PILLAR,2000,false,"Quartz Pillar");
                add(out,"calcite",Material.CALCITE,500,false,"Calcite");
                add(out,"tuff_bricks",Material.TUFF_BRICKS,450,false,"Tuff Bricks");
                add(out,"deepslate_bricks",Material.DEEPSLATE_BRICKS,500,false,"Deepslate Bricks");
                add(out,"polished_deepslate",Material.POLISHED_DEEPSLATE,450,false,"Polished Deepslate");
                add(out,"blackstone",Material.BLACKSTONE,350,false,"Blackstone");
                add(out,"polished_blackstone",Material.POLISHED_BLACKSTONE,450,false,"Polished Blackstone");
                add(out,"bricks",Material.BRICKS,500,false,"Bricks");
                add(out,"sandstone",Material.SANDSTONE,300,false,"Sandstone");
                add(out,"red_sandstone",Material.RED_SANDSTONE,400,false,"Red Sandstone");
                add(out,"glass",Material.GLASS,250,false,"Glass");
                add(out,"tinted_glass",Material.TINTED_GLASS,1200,false,"Tinted Glass");
                add(out,"white_stained_glass",Material.WHITE_STAINED_GLASS,350,false,"White Stained Glass");
                add(out,"glass_pane",Material.GLASS_PANE,200,false,"Glass Pane");
                add(out,"white_concrete",Material.WHITE_CONCRETE,400,false,"White Concrete");
                add(out,"red_concrete",Material.RED_CONCRETE,400,false,"Red Concrete");
                add(out,"blue_concrete",Material.BLUE_CONCRETE,400,false,"Blue Concrete");
                add(out,"black_concrete",Material.BLACK_CONCRETE,450,false,"Black Concrete");
                add(out,"white_concrete_powder",Material.WHITE_CONCRETE_POWDER,250,false,"White Concrete Powder");
                add(out,"terracotta",Material.TERRACOTTA,400,false,"Terracotta");
                add(out,"oak_planks",Material.OAK_PLANKS,200,false,"Oak Planks");
                add(out,"spruce_planks",Material.SPRUCE_PLANKS,200,false,"Spruce Planks");
                add(out,"dark_oak_planks",Material.DARK_OAK_PLANKS,250,false,"Dark Oak Planks");
                add(out,"stone_slab",Material.STONE_SLAB,200,false,"Stone Slab");
                add(out,"stone_stairs",Material.STONE_BRICK_STAIRS,250,false,"Stone Brick Stairs");
                add(out,"lantern",Material.LANTERN,800,false,"Lantern");
                add(out,"sea_lantern",Material.SEA_LANTERN,1200,false,"Sea Lantern");
                add(out,"glowstone",Material.GLOWSTONE,600,false,"Glowstone");
                add(out,"shroomlight",Material.SHROOMLIGHT,900,false,"Shroomlight");
                add(out,"moss_block",Material.MOSS_BLOCK,500,false,"Moss Block");
            }
            case "Shards" -> {
                out.add(gear("shard_silk_pick",Material.NETHERITE_PICKAXE,1500,"Shard Pickaxe (Silk Touch)",new Enchantment[]{Enchantment.EFFICIENCY,Enchantment.UNBREAKING,Enchantment.MENDING,Enchantment.SILK_TOUCH},new int[]{5,3,1,1},"shard3x3"));
                out.add(gear("shard_fortune_pick",Material.NETHERITE_PICKAXE,1500,"Shard Pickaxe (Fortune III)",new Enchantment[]{Enchantment.EFFICIENCY,Enchantment.UNBREAKING,Enchantment.MENDING,Enchantment.FORTUNE},new int[]{5,3,1,3},"shard3x3"));
                out.add(gear("shard_shovel",Material.NETHERITE_SHOVEL,1300,"Shard Shovel",new Enchantment[]{Enchantment.EFFICIENCY,Enchantment.UNBREAKING,Enchantment.MENDING},new int[]{5,3,1},"shard3x3"));
                out.add(gear("shard_axe",Material.NETHERITE_AXE,1500,"Shard Axe",new Enchantment[]{Enchantment.EFFICIENCY,Enchantment.UNBREAKING,Enchantment.MENDING},new int[]{5,3,1},"treechop"));
                add(out,"common_key",Material.WHITE_SHULKER_BOX,100,true,"Common Crate Key"); add(out,"gold_key",Material.YELLOW_SHULKER_BOX,500,true,"Gold Crate Key"); add(out,"mythic_key",Material.RED_SHULKER_BOX,1000,true,"Mythic Crate Key"); add(out,"amethyst_key",Material.PURPLE_SHULKER_BOX,1500,true,"Amethyst Crate Key");
                spawner(out,"skeleton",EntityType.SKELETON,500); spawner(out,"cow",EntityType.COW,300); spawner(out,"pig",EntityType.PIG,300); spawner(out,"spider",EntityType.SPIDER,500); spawner(out,"creeper",EntityType.CREEPER,500); spawner(out,"blaze",EntityType.BLAZE,750); spawner(out,"iron_golem",EntityType.IRON_GOLEM,750); spawner(out,"zombie_piglin",EntityType.ZOMBIFIED_PIGLIN,1000);
            }
        }
        return out;
    }
    private void add(List<ShopProduct> l,String id,Material m,long price,boolean shards,String display){l.add(new ShopProduct(id,m,price,shards,display,new Enchantment[0],new int[0],""));}
    private ShopProduct gear(String id,Material m,long price,String display,Enchantment[] ench,int[] levels,String special){return new ShopProduct(id,m,price,id.startsWith("shard_"),display,ench,levels,special);}
    private void spawner(List<ShopProduct> l,String id,EntityType type,long price){l.add(new ShopProduct("spawner_"+id,Material.SPAWNER,price,true,prettyName(id)+" Spawner",new Enchantment[0],new int[0],"spawner:"+type.name()));}
    private String prettyName(String s){String[] parts=s.split("_");StringJoiner j=new StringJoiner(" ");for(String x:parts)j.add(Character.toUpperCase(x.charAt(0))+x.substring(1));return j.toString();}
    private ItemStack productIcon(ShopProduct product) {
        ItemStack stack=new ItemStack(product.material());
        ItemMeta meta=stack.getItemMeta(); meta.setDisplayName(MunchySMP.color(product.special().startsWith("spawner:") ? "&f"+product.display() : "&d"+product.display()));
        if(!product.special().startsWith("spawner:")) {
            List<String> lore=new ArrayList<>(); lore.add("§7Price: §f"+product.price()+(product.shards()?" shards":""));
            if(product.special().equals("shard3x3"))lore.add("§dMines a 3x3 area · 2,500 durability");
            if(product.special().equals("treechop"))lore.add("§dChops a whole tree · 2,500 durability");
            lore.add("§eClick to purchase"); meta.setLore(lore);
        }
        meta.getPersistentDataContainer().set(new NamespacedKey(plugin,"shop_product"),PersistentDataType.STRING,product.id());
        stack.setItemMeta(meta);
        if(product.special().startsWith("spawner:")) {
            try { org.bukkit.inventory.meta.BlockStateMeta bm=(org.bukkit.inventory.meta.BlockStateMeta)stack.getItemMeta(); org.bukkit.block.CreatureSpawner cs=(org.bukkit.block.CreatureSpawner)bm.getBlockState(); cs.setSpawnedType(EntityType.valueOf(product.special().substring(8))); bm.setBlockState(cs); bm.getPersistentDataContainer().set(new NamespacedKey(plugin,"stacked_spawner_type"),PersistentDataType.STRING,product.special().substring(8)); stack.setItemMeta(bm); } catch(Exception ignored){}
        }
        if(product.enchants().length>0){ItemMeta im=stack.getItemMeta();for(int i=0;i<product.enchants().length;i++)im.addEnchant(product.enchants()[i],product.levels()[i],true);if(product.special().equals("shard3x3")||product.special().equals("treechop")){im.setUnbreakable(true);im.getPersistentDataContainer().set(new NamespacedKey(plugin,"munchy_special_tool"),PersistentDataType.STRING,product.id());im.getPersistentDataContainer().set(new NamespacedKey(plugin,"munchy_tool_damage"),PersistentDataType.INTEGER,0);}stack.setItemMeta(im);}
        return stack;
    }
    private void openCategory(Player p,String category){
        shopCategories.put(p.getUniqueId(),category);
        int quantity=shopQuantities.getOrDefault(p.getUniqueId(),1);
        Inventory inv=Bukkit.createInventory(null,54,categoryTitle(category));
        inv.setItem(0,item(Material.PAPER,"&eBuying: &f"+quantity,"&7Choose how many of each item to buy"));
        inv.setItem(2,item(Material.REDSTONE,"&cBuy 1","&7Purchase one item"));
        inv.setItem(3,item(Material.GOLD_INGOT,"&eBuy 10","&7Purchase ten items"));
        inv.setItem(5,item(Material.DIAMOND,"&bBuy 64","&7Purchase one full stack"));
        inv.setItem(6,item(Material.NAME_TAG,"&dCustom amount","&7Click, then type a number in chat"));
        inv.setItem(4,item(Material.ARROW,"&cBack to Shop","&7Return to categories"));
        int[] grid={10,11,12,13,14,15,16,19,20,21,22,23,24,25,28,29,30,31,32,33,34,37,38,39,40,41,42,43,46,47,48,49,50,51,52};
        List<ShopProduct> list=products(category);
        for(int i=0;i<Math.min(grid.length,list.size());i++){
            ItemStack icon=productIcon(list.get(i));
            ItemMeta meta=icon.getItemMeta();
            List<String> lore=meta.hasLore()?new ArrayList<>(meta.getLore()):new ArrayList<>();
            lore.add("§7Selected quantity: §f"+quantity);
            lore.add("§7Total: §a"+(list.get(i).shards()?(list.get(i).price()*quantity)+" shards":plugin.money(list.get(i).price()*quantity)));
            meta.setLore(lore);icon.setItemMeta(meta);inv.setItem(grid[i],icon);
        }
        p.openInventory(inv);
    }

    @EventHandler public void onShopQuantityChat(AsyncPlayerChatEvent event){
        Player p=event.getPlayer();
        if(!awaitingShopQuantity.remove(p.getUniqueId()))return;
        event.setCancelled(true);
        String input=event.getMessage().trim();
        int amount;
        try{amount=Integer.parseInt(input);}catch(NumberFormatException ex){p.sendMessage("§cEnter a whole number between 1 and 2304.");return;}
        if(amount<1||amount>2304){p.sendMessage("§cEnter a whole number between 1 and 2304.");return;}
        shopQuantities.put(p.getUniqueId(),amount);
        String category=shopCategories.getOrDefault(p.getUniqueId(),"Blocks");
        Bukkit.getScheduler().runTask(plugin,()->openCategory(p,category));
    }
    private int blockQuantity(Player p, String id) {
        return blockQuantities.computeIfAbsent(p.getUniqueId(), key -> new HashMap<>()).getOrDefault(id, 1);
    }

    private void openBlockQuantity(Player p, ShopProduct product) {
        selectedBlockProducts.put(p.getUniqueId(), product.id());
        int quantity = blockQuantity(p, product.id());
        Inventory inv = Bukkit.createInventory(null, 27, BLOCK_ITEM_PREFIX + product.display());
        inv.setItem(4, productIcon(product));
        inv.setItem(9, item(Material.REDSTONE, "&c-64", "&7Remove 64 from this item's quantity"));
        inv.setItem(10, item(Material.REDSTONE_TORCH, "&c-10", "&7Remove 10"));
        inv.setItem(11, item(Material.RED_DYE, "&c-1", "&7Remove 1"));
        inv.setItem(13, item(Material.PAPER, "&eQuantity: &f" + quantity, "&7This quantity is saved for this block only."));
        inv.setItem(15, item(Material.LIME_DYE, "&a+1", "&7Add 1"));
        inv.setItem(16, item(Material.LIME_STAINED_GLASS_PANE, "&a+10", "&7Add 10"));
        inv.setItem(17, item(Material.EMERALD, "&a+64", "&7Add 64"));
        inv.setItem(22, item(Material.GOLD_INGOT, "&aBuy " + quantity, "&7Total: &f" + plugin.money(product.price() * quantity)));
        inv.setItem(26, item(Material.ARROW, "&cBack to Blocks"));
        p.openInventory(inv);
    }

    private void handleBlockQuantityClick(Player p, int slot) {
        String id = selectedBlockProducts.get(p.getUniqueId());
        if (id == null) return;
        ShopProduct product = products("Blocks").stream().filter(x -> x.id().equals(id)).findFirst().orElse(null);
        if (product == null) return;
        int quantity = blockQuantity(p, id);
        if (slot == 9) quantity -= 64;
        else if (slot == 10) quantity -= 10;
        else if (slot == 11) quantity -= 1;
        else if (slot == 15) quantity += 1;
        else if (slot == 16) quantity += 10;
        else if (slot == 17) quantity += 64;
        else if (slot == 22) { purchase(p, product, quantity); openCategory(p, "Blocks"); return; }
        else if (slot == 26) { openCategory(p, "Blocks"); return; }
        quantity = Math.max(1, Math.min(2304, quantity));
        blockQuantities.get(p.getUniqueId()).put(id, quantity);
        openBlockQuantity(p, product);
    }

    private static final String PLAYER_PERMS_PREFIX = "§5§lPlayer Permissions: §d";
    private final Map<UUID, UUID> staffPermTargets = new HashMap<>();
        private static final List<String> EDITABLE_PERMS = List.of("member", "sell", "worth", "auction", "bounty", "homes", "rtp", "crate", "admin", "mod", "staff", "rank", "helper", "owner", "dev", "forcetpa", "kit.pvp", "kit.vip", "kit.elite", "kit.prime", "kit.pig", "kit.pig+", "kit.media", "kit.media+", "command.nv", "command.fly", "command.ffa", "command.worth", "command.sell", "command.bal", "command.pay", "command.ah", "command.bounty", "command.sethome", "command.home", "command.delhome", "command.menu", "command.orders", "command.survival", "command.rtp", "command.crates", "command.keyall", "command.multipliers", "command.stats", "command.tpa", "command.tpahere", "command.tpaccept", "command.tpdeny", "command.tpcancel", "command.tpatoggle", "command.settings", "command.protect", "command.chunkypregen", "command.munchysmp", "command.staffperms", "command.maintenance", "command.remove", "command.setrank", "command.delrank", "command.rank", "command.ftp", "command.staffmode", "command.vanish", "command.freeze", "command.unfreeze", "command.sus", "command.ban", "command.tempban", "command.kick", "command.mute", "command.tempmute", "command.unban", "command.unmute", "command.warn", "command.history", "command.staffchat", "command.invsee", "command.enderchest", "command.shop", "command.blocks", "command.sharddrill", "command.afk", "command.spawn", "command.shards", "command.eco", "command.kit", "command.leaderboard", "command.npc", "command.baltop", "command.lead", "command.tabip", "command.clientinfo", "command.ipban", "command.afkset", "command.playershop", "command.spawner", "command.homeset");
    private void openStaffPermsHome(Player p) {
        Inventory inv = Bukkit.createInventory(null, 54, STAFF_PERMS_HOME);
        Map<UUID, org.bukkit.OfflinePlayer> targets = new LinkedHashMap<>();
        for (org.bukkit.OfflinePlayer target : Bukkit.getOfflinePlayers()) {
            if (target.getName() == null || isProtectedRank(target.getUniqueId())) continue;
            targets.put(target.getUniqueId(), target);
        }
        // Include online players even if the server has not cached them as offline players yet.
        for (Player target : Bukkit.getOnlinePlayers()) targets.put(target.getUniqueId(), target);
        int slot = 0;
        for (org.bukkit.OfflinePlayer target : targets.values()) {
            if (slot >= 45) break;
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta meta = (SkullMeta) head.getItemMeta();
            meta.setOwningPlayer(target);
            meta.getPersistentDataContainer().set(new NamespacedKey(plugin, "staff-perms-target"), PersistentDataType.STRING, target.getUniqueId().toString());
            meta.setDisplayName("§e" + target.getName());
            meta.setLore(List.of("§7Click to edit this player's permissions.", "§7Works while they are offline."));
            head.setItemMeta(meta);
            inv.setItem(slot++, head);
        }
        inv.setItem(49, item(Material.BARRIER, "&cClose"));
        p.openInventory(inv);
    }

    private boolean staffPermRankDefault(org.bukkit.OfflinePlayer target, String permission) {
        Player online = Bukkit.getPlayer(target.getUniqueId());
        if (online != null) return staffPermRankDefault(online, permission);
        String rank = ranks.getOrDefault(target.getUniqueId(), "default").toLowerCase(Locale.ROOT);
        if (permission.equals("member")) return true;
        if (permission.equals("admin") || permission.equals("mod") || permission.equals("staff"))
            return staffPermissions.getBoolean("ranks." + rank + "." + permission, false);
        if (permission.startsWith("kit.")) {
            String kit = permission.substring(4);
            return switch (rank) {
                case "pig+" -> List.of("vip", "elite", "prime", "pig", "pig+", "media", "media+").contains(kit);
                case "pig" -> List.of("vip", "elite", "prime", "pig").contains(kit);
                case "prime" -> List.of("vip", "elite", "prime").contains(kit);
                case "elite" -> List.of("vip", "elite").contains(kit);
                case "vip" -> kit.equals("vip");
                case "media" -> kit.equals("media");
                case "media+" -> List.of("media", "media+").contains(kit);
                default -> false;
            };
        }
        if (!permission.startsWith("command.")) return false;
        String command = permission.substring("command.".length());
        String fallback = switch (command) {
            case "staffmode", "vanish", "staffchat" -> "staff";
            case "freeze", "unfreeze", "clientinfo", "ipban", "ban", "tempban", "kick",
                    "mute", "tempmute", "unban", "unmute", "warn", "history", "invsee" -> "mod";
            case "sus", "afkset", "sharddrill", "spawner" -> "admin";
            case "ftp" -> "forcetpa";
            case "setrank", "delrank" -> "rank";
            case "tabip", "staffperms", "maintenance", "remove", "eco", "bal", "keyall",
                    "protect", "chunkypregen", "munchysmp", "npc" -> "owner";
            default -> null;
        };
        if (fallback == null) return true;
        return switch (fallback) {
            case "staff", "mod", "admin" -> staffPermissions.getBoolean("ranks." + rank + "." + fallback, false);
            case "forcetpa", "rank", "owner" -> false;
            default -> false;
        };
    }

    private void openStaffPermsPlayer(Player staff, org.bukkit.OfflinePlayer target) {
        staffPermTargets.put(staff.getUniqueId(), target.getUniqueId());
        int pageSize = 36;
        int pageCount = (EDITABLE_PERMS.size() + pageSize - 1) / pageSize;
        int page = Math.max(0, Math.min(staffPermPages.getOrDefault(staff.getUniqueId(), 0), pageCount - 1));
        staffPermPages.put(staff.getUniqueId(), page);
        String targetName = target.getName() == null ? target.getUniqueId().toString() : target.getName();
        Inventory inv = Bukkit.createInventory(null, 54, PLAYER_PERMS_PREFIX + targetName);
        inv.setItem(4, item(Material.BOOK, "&d" + targetName + "'s permissions",
                "&7Page: &f" + (page + 1) + " of " + pageCount,
                "&aGreen dye = ON", "&cRed dye = OFF",
                "&7Click a dye to toggle that permission.",
                "&7Offline editing is supported."));

        int start = page * pageSize;
        int end = Math.min(start + pageSize, EDITABLE_PERMS.size());
        for (int index = start; index < end; index++) {
            String perm = EDITABLE_PERMS.get(index);
            String key = "players." + target.getUniqueId() + "." + perm;
            boolean rankDefault = staffPermRankDefault(target, perm);
            boolean override = staffPermissions.contains(key);
            boolean enabled = override ? staffPermissions.getBoolean(key) : rankDefault;
            String state = override ? "Custom override" : "Rank default";
            int slot = 9 + (index - start);
            inv.setItem(slot, item(enabled ? Material.GREEN_DYE : Material.RED_DYE,
                    (enabled ? "&a" : "&c") + perm.toUpperCase(Locale.ROOT),
                    "&7Permission: &fmunchysmp." + perm,
                    "&7Status: " + (enabled ? "&aON" : "&cOFF"),
                    "&7" + state, "&eClick to toggle."));
        }
        if (page > 0) inv.setItem(45, item(Material.ARROW, "&ePrevious page"));
        inv.setItem(49, item(Material.BARRIER, "&eBack", "&7Return to player list.",
                "&7Page " + (page + 1) + " of " + pageCount));
        if (end < EDITABLE_PERMS.size()) inv.setItem(53, item(Material.ARROW, "&eNext page"));
        staff.openInventory(inv);
    }
    @EventHandler public void onInventoryClick(InventoryClickEvent e) {
        if (e.getWhoClicked() instanceof Player susStaff && handleSusGuiClick(susStaff, e)) return;
        if (e.getWhoClicked() instanceof Player staffPlayer) {
            String guiTitle = e.getView().getTitle();
            if (guiTitle.equals(STAFF_PERMS_HOME) || guiTitle.startsWith(PLAYER_PERMS_PREFIX)) {
                e.setCancelled(true);
                if (!isOwnerOrDev(staffPlayer) || e.getClickedInventory() != e.getView().getTopInventory()) return;
                ItemStack selected = e.getCurrentItem();
                if (selected == null || !selected.hasItemMeta()) return;
                if (guiTitle.equals(STAFF_PERMS_HOME)) {
                    if (selected.getType() == Material.BARRIER) { staffPlayer.closeInventory(); return; }
                    if (selected.getItemMeta() instanceof SkullMeta skull) {
                        String targetId = skull.getPersistentDataContainer().get(
                                new NamespacedKey(plugin, "staff-perms-target"), PersistentDataType.STRING);
                        org.bukkit.OfflinePlayer target = null;
                        if (targetId != null) {
                            try { target = Bukkit.getOfflinePlayer(UUID.fromString(targetId)); }
                            catch (IllegalArgumentException ignored) { }
                        }
                        if (target == null && skull.getOwningPlayer() != null) target = skull.getOwningPlayer();
                        if (target != null && !isProtectedRank(target.getUniqueId()))
                            openStaffPermsPlayer(staffPlayer, target);
                    }
                    return;
                }
                String display = ChatColor.stripColor(selected.getItemMeta().getDisplayName()).toLowerCase(Locale.ROOT);
                UUID targetId = staffPermTargets.get(staffPlayer.getUniqueId());
                org.bukkit.OfflinePlayer target = targetId == null ? null : Bukkit.getOfflinePlayer(targetId);
                if (display.equals("back")) { staffPermPages.remove(staffPlayer.getUniqueId()); openStaffPermsHome(staffPlayer); return; }
                if (display.equals("previous page")) { staffPermPages.put(staffPlayer.getUniqueId(), Math.max(0, staffPermPages.getOrDefault(staffPlayer.getUniqueId(), 0) - 1)); if (target != null) openStaffPermsPlayer(staffPlayer, target); return; }
                if (display.equals("next page")) { staffPermPages.put(staffPlayer.getUniqueId(), staffPermPages.getOrDefault(staffPlayer.getUniqueId(), 0) + 1); if (target != null) openStaffPermsPlayer(staffPlayer, target); return; }
                if (target == null) { staffPlayer.sendMessage("§cCould not load that player."); openStaffPermsHome(staffPlayer); return; }
                String perm = display;
                if (EDITABLE_PERMS.contains(perm)) {
                    String key = "players." + target.getUniqueId() + "." + perm;
                    boolean current = staffPermissions.contains(key) ? staffPermissions.getBoolean(key) : staffPermRankDefault(target, perm);
                    staffPermissions.set(key, !current);
                    save(staffPermissions, staffPermissionsFile);
                    Player onlineTarget = Bukkit.getPlayer(target.getUniqueId());
                    if (onlineTarget != null) applyRank(onlineTarget);
                    openStaffPermsPlayer(staffPlayer, target);
                    String targetName = target.getName() == null ? target.getUniqueId().toString() : target.getName();
                    staffPlayer.sendMessage("§a" + perm + " permission for " + targetName + " set to " + (!current ? "ON" : "OFF") + ".");
                }
                return;
            }
        }
        if(!(e.getWhoClicked() instanceof Player p))return;String title=e.getView().getTitle();
        if (title.startsWith(BLOCK_ITEM_PREFIX)) {
            e.setCancelled(true);
            if (e.getClickedInventory() == e.getView().getTopInventory()) handleBlockQuantityClick(p, e.getRawSlot());
            return;
        }
        if(!title.equals(SHOP_TITLE)&&!title.startsWith(MunchySMP.color("&5Shop: &d")))return;
        e.setCancelled(true);if(e.getClickedInventory()==null||e.getClickedInventory()!=e.getView().getTopInventory())return;
        ItemStack clicked=e.getCurrentItem();if(clicked==null||!clicked.hasItemMeta())return;
        if(title.equals(SHOP_TITLE)){String n=ChatColor.stripColor(clicked.getItemMeta().getDisplayName());if(Set.of("PvP","Redstone","Blocks","End","Nether","Food","Shards").contains(n))openCategory(p,n);return;}
        String display=ChatColor.stripColor(clicked.getItemMeta().getDisplayName());
        String category=ChatColor.stripColor(title).replace("Shop: ","");
        if(clicked.getType()==Material.ARROW){openShop(p);return;}
        if(display.equals("Buy 1")){shopQuantities.put(p.getUniqueId(),1);openCategory(p,category);return;}
        if(display.equals("Buy 10")){shopQuantities.put(p.getUniqueId(),10);openCategory(p,category);return;}
        if(display.equals("Buy 64")){shopQuantities.put(p.getUniqueId(),64);openCategory(p,category);return;}
        if(display.equals("Custom amount")){awaitingShopQuantity.add(p.getUniqueId());p.closeInventory();p.sendMessage("§dShop §7» §fType the amount you want to buy (1-2304) in chat.");return;}
        String id=clicked.getItemMeta().getPersistentDataContainer().get(new NamespacedKey(plugin,"shop_product"),PersistentDataType.STRING);if(id==null)return;
        ShopProduct product=products(category).stream().filter(x->x.id().equals(id)).findFirst().orElse(null);if(product==null)return;
        if (category.equalsIgnoreCase("Blocks")) { openBlockQuantity(p, product); return; }
        purchase(p,product,shopQuantities.getOrDefault(p.getUniqueId(),1));
    }

    private void openSusGui(Player staff) {
        Inventory inv = Bukkit.createInventory(null, 54, SUS_GUI_TITLE);
        int slot = 0;
        for (var entry : suspicious.entrySet()) {
            if (slot >= 45) break;
            OfflinePlayer target = Bukkit.getOfflinePlayer(entry.getKey());
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta meta = (SkullMeta) head.getItemMeta();
            meta.setOwningPlayer(target);
            meta.setDisplayName("§c" + (target.getName() == null ? entry.getKey().toString() : target.getName()));
            List<String> lore = new ArrayList<>();
            lore.add("§7Flags: §f" + entry.getValue().size());
            lore.add("§eClick to review");
            for (String flag : entry.getValue()) lore.add("§8• §7" + flag);
            meta.setLore(lore);
            head.setItemMeta(meta);
            inv.setItem(slot++, head);
        }
        if (slot == 0) inv.setItem(22, item(Material.LIME_STAINED_GLASS_PANE, "&aNo suspicious players", "&7No movement flags recorded."));
        staff.openInventory(inv);
    }

    private void openSusDetail(Player staff, UUID targetId) {
        susGuiTargets.put(staff.getUniqueId(), targetId);
        OfflinePlayer target = Bukkit.getOfflinePlayer(targetId);
        String name = target.getName() == null ? "Unknown" : target.getName();
        Inventory inv = Bukkit.createInventory(null, 54, SUS_DETAIL_PREFIX + name);
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta skull = (SkullMeta) head.getItemMeta();
        skull.setOwningPlayer(target);
        skull.setDisplayName("§c" + name);
        skull.setLore(List.of("§7Total flags: §f" + suspicious.getOrDefault(targetId, List.of()).size()));
        head.setItemMeta(skull);
        inv.setItem(4, head);
        List<String> flags = suspicious.getOrDefault(targetId, List.of());
        for (int i = 0; i < flags.size() && i < 28; i++) inv.setItem(10 + i, item(Material.PAPER, "&eFlag #" + (i + 1), "&7" + flags.get(i)));
        inv.setItem(45, item(Material.BARRIER, "&cClear Flags"));
        inv.setItem(47, item(Material.COMPASS, "&bTeleport to Player"));
        inv.setItem(49, item(Material.ARROW, "&eBack"));
        staff.openInventory(inv);
    }

    private boolean handleSusGuiClick(Player staff, InventoryClickEvent event) {
        String title = event.getView().getTitle();
        if (!title.equals(SUS_GUI_TITLE) && !title.startsWith(SUS_DETAIL_PREFIX)) return false;
        event.setCancelled(true);
        if (event.getClickedInventory() != event.getView().getTopInventory()) return true;
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null) return true;
        if (title.equals(SUS_GUI_TITLE)) {
            if (clicked.getItemMeta() instanceof SkullMeta skull && skull.getOwningPlayer() != null)
                openSusDetail(staff, skull.getOwningPlayer().getUniqueId());
            return true;
        }
        UUID targetId = susGuiTargets.get(staff.getUniqueId());
        if (targetId == null) { openSusGui(staff); return true; }
        if (event.getRawSlot() == 49) { openSusGui(staff); return true; }
        if (event.getRawSlot() == 45) {
            suspicious.remove(targetId);
            susData.set(targetId.toString(), null);
            save(susData, susFile);
            staff.sendMessage("§aCleared suspicious flags.");
            openSusGui(staff);
            return true;
        }
        if (event.getRawSlot() == 47) {
            Player target = Bukkit.getPlayer(targetId);
            if (target == null) staff.sendMessage("§cThat player is offline.");
            else staff.teleport(target);
            return true;
        }
        return true;
    }

    private void removeShopPurchaseMetadata(ItemStack stack) {
        if (stack == null || stack.getType().isAir() || !stack.hasItemMeta()) return;
        ItemMeta meta = stack.getItemMeta();
        NamespacedKey shopKey = new NamespacedKey(plugin, "shop_product");
        if (!meta.getPersistentDataContainer().has(shopKey, PersistentDataType.STRING)) return;
        meta.getPersistentDataContainer().remove(shopKey);
        // Older shop purchases included the product name and price lore, which
        // made otherwise identical items refuse to stack.
        meta.setDisplayName(null);
        meta.setLore(null);
        stack.setItemMeta(meta);
    }

    private void purchase(Player p,ShopProduct product,int quantity){
        quantity=Math.max(1,Math.min(2304,quantity));
        long total=product.price()*quantity;
        if(product.shards()&&currentShards(p)<total){p.sendMessage("§cNot enough shards. Total price: "+total+" shards.");return;}
        if(!product.shards()&&plugin.economy().balance(p)<total){p.sendMessage("§cNot enough money. Total price: "+plugin.money(total));return;}
        ItemStack reward=product.id().endsWith("_key")?null:productIcon(product);
        if(reward!=null){
            ItemMeta rm=reward.getItemMeta();
            if(rm!=null) {
                rm.getPersistentDataContainer().remove(new NamespacedKey(plugin,"shop_product"));
                // Ordinary shop goods must stack with the same items already in a player's inventory.
                // Their category display name and purchase lore belong only on the shop icon.
                if(product.special().isEmpty()) {
                    rm.setDisplayName(null);
                    rm.setLore(null);
                }
                reward.setItemMeta(rm);
            }
        }
        if(product.special().startsWith("spawner:")){try{org.bukkit.inventory.meta.BlockStateMeta bm=(org.bukkit.inventory.meta.BlockStateMeta)reward.getItemMeta();org.bukkit.block.CreatureSpawner cs=(org.bukkit.block.CreatureSpawner)bm.getBlockState();cs.setSpawnedType(EntityType.valueOf(product.special().substring(8)));bm.setBlockState(cs);bm.getPersistentDataContainer().set(new NamespacedKey(plugin,"stacked_spawner_type"),PersistentDataType.STRING,product.special().substring(8));reward.setItemMeta(bm);}catch(Exception ex){p.sendMessage("§cCould not create that spawner.");return;}}
        if(product.shards())setCurrentShards(p,currentShards(p)-total);else plugin.economy().withdraw(p,total);
        if(product.id().endsWith("_key")){String tier=product.id().replace("_key","");CrateManager.addKey(plugin,p.getUniqueId(),tier,quantity);p.sendMessage("§aPurchased "+quantity+" "+tier.substring(0,1).toUpperCase(Locale.ROOT)+tier.substring(1)+" Crate key(s) for "+total+". Use /crates to view your keys.");}
        else {
            reward.setAmount(quantity);
            // Fill matching partial stacks first, then let Bukkit place any remainder in empty slots.
            Inventory inventory = p.getInventory();
            int remaining = quantity;
            for (int slot = 0; slot < inventory.getStorageContents().length && remaining > 0; slot++) {
                ItemStack existing = inventory.getItem(slot);
                if (existing == null || existing.getType().isAir()) continue;
                removeShopPurchaseMetadata(existing);
                if (!existing.isSimilar(reward)) continue;
                int room = Math.max(0, existing.getMaxStackSize() - existing.getAmount());
                if (room == 0) continue;
                int moved = Math.min(room, remaining);
                existing.setAmount(existing.getAmount() + moved);
                remaining -= moved;
            }
            Map<Integer,ItemStack> overflow;
            if (remaining > 0) {
                ItemStack remainder = reward.clone();
                remainder.setAmount(remaining);
                overflow = inventory.addItem(remainder);
            } else {
                overflow = new HashMap<>();
            }
            int leftover=overflow.values().stream().mapToInt(ItemStack::getAmount).sum();
            if(leftover>0){long refund=product.price()*leftover;if(product.shards())setCurrentShards(p,currentShards(p)+refund);else plugin.economy().deposit(p,refund);p.sendMessage("§eInventory space limited the purchase; refunded "+leftover+" item(s).");}
            p.sendMessage("§aPurchased "+(quantity-leftover)+"x "+product.display()+".");
        }
    }

    @EventHandler public void onChangedWorld(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        if (plugin.worlds().isSpawn(player.getWorld())) return;
        if (staffMode.getOrDefault(player.getUniqueId(), false)
                || player.getGameMode() == GameMode.CREATIVE
                || player.getGameMode() == GameMode.SPECTATOR) return;
        if (player.isFlying()) player.setFlying(false);
        if (player.getAllowFlight()) player.setAllowFlight(false);
    }

    // Consolidate nearby identical block drops so partial stacks are filled before new stacks remain.
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onItemSpawn(ItemSpawnEvent event) {
        Item spawned = event.getEntity();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!spawned.isValid() || spawned.isDead()) return;
            ItemStack stack = spawned.getItemStack();
            int remaining = stack.getAmount();
            for (org.bukkit.entity.Entity nearby : spawned.getNearbyEntities(1.5, 1.5, 1.5)) {
                if (!(nearby instanceof Item other) || other.equals(spawned) || !other.isValid()) continue;
                ItemStack existing = other.getItemStack();
                if (!existing.isSimilar(stack) || existing.getAmount() >= existing.getMaxStackSize()) continue;
                int moved = Math.min(remaining, existing.getMaxStackSize() - existing.getAmount());
                existing.setAmount(existing.getAmount() + moved);
                other.setItemStack(existing);
                remaining -= moved;
                if (remaining <= 0) {
                    spawned.remove();
                    return;
                }
            }
            if (remaining != stack.getAmount()) {
                stack.setAmount(remaining);
                spawned.setItemStack(stack);
            }
        });
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onTeleport(org.bukkit.event.player.PlayerTeleportEvent event) {
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        recentTeleport.put(id, System.currentTimeMillis());
        // Any successful teleport outside the AFK sanctuary (including /spawn, /rtp and /ffa) ends AFK mode.
        // This prevents the movement guard from trapping the player at their new destination.
        if (afk.contains(id) && (event.getTo() == null || !insideAfkBubble(event.getTo()))) {
            afk.remove(id);
            resetAfkTimer(id.toString());
        }
    }
    @EventHandler public void onMove(PlayerMoveEvent e) {
        if (e instanceof org.bukkit.event.player.PlayerTeleportEvent) return;
        Player p = e.getPlayer();
        if (e.getTo() != null && plugin.getConfig().getBoolean("afk-area.bubble-enabled", false)
                && (insideAfkBubble(e.getFrom()) || afk.contains(p.getUniqueId()))
                && !insideAfkBubble(e.getTo())) {
            e.setTo(e.getFrom());
            p.sendActionBar(net.kyori.adventure.text.Component.text("§cYou must stay inside the AFK bubble."));
            return;
        }
        if (frozen.contains(p.getUniqueId()) && e.getTo() != null
                && (e.getFrom().getX() != e.getTo().getX() || e.getFrom().getZ() != e.getTo().getZ())) {
            e.setTo(e.getFrom());
            return;
        }
        if (e.getTo() == null || p.isFlying() || p.isInsideVehicle() || p.isGliding()
                || p.getGameMode() != GameMode.SURVIVAL) return;
        if (System.currentTimeMillis() - recentTeleport.getOrDefault(p.getUniqueId(), 0L) < 1500L) return;
        double dx = e.getTo().getX() - e.getFrom().getX();
        double dz = e.getTo().getZ() - e.getFrom().getZ();
        if (dx*dx + dz*dz > 25.0 && p.getVelocity().getY() >= -0.1) flag(p, "Unusual horizontal movement");
    }
    private void flag(Player p,String why){List<String> list=suspicious.computeIfAbsent(p.getUniqueId(),k->new ArrayList<>());if(list.size()>100)list.remove(0);long now=System.currentTimeMillis();list.add(now+": "+why);susData.set(p.getUniqueId().toString(),list);save(susData,susFile);for(Player staff:Bukkit.getOnlinePlayers())if(staff.isOp()||staff.hasPermission("munchysmp.admin"))staff.sendMessage("§c[SUS] §e"+p.getName()+" §7- "+why);if(why.equals("Unusual horizontal movement")){Deque<Long> times=movementFlagTimes.computeIfAbsent(p.getUniqueId(),k->new ArrayDeque<>());while(!times.isEmpty()&&now-times.peekFirst()>10_000L)times.removeFirst();times.addLast(now);if(times.size()>=3){movementFlagTimes.remove(p.getUniqueId());p.kickPlayer("§cMunchySMP AntiCheat\n§7Repeated suspicious movement detected.");}}}

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSpawnerBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        if (block.getType() != Material.SPAWNER) return;

        org.bukkit.block.BlockState state = block.getState();
        if (!(state instanceof org.bukkit.block.CreatureSpawner spawner)) return;

        ItemStack spawnerItem = new ItemStack(Material.SPAWNER);
        org.bukkit.inventory.meta.BlockStateMeta meta =
                (org.bukkit.inventory.meta.BlockStateMeta) spawnerItem.getItemMeta();
        org.bukkit.block.CreatureSpawner itemSpawner =
                (org.bukkit.block.CreatureSpawner) meta.getBlockState();
        itemSpawner.setSpawnedType(spawner.getSpawnedType());
        meta.setBlockState(itemSpawner);
        meta.getPersistentDataContainer().set(
                new NamespacedKey(plugin, "stacked_spawner_type"),
                PersistentDataType.STRING,
                spawner.getSpawnedType().name());
        spawnerItem.setItemMeta(meta);

        event.setDropItems(false);
        event.setExpToDrop(0);
        Map<Integer, ItemStack> overflow = event.getPlayer().getInventory().addItem(spawnerItem);
        for (ItemStack leftover : overflow.values()) {
            block.getWorld().dropItemNaturally(block.getLocation().add(0.5, 0.5, 0.5), leftover);
        }
    }

    @EventHandler public void onShardShopToolBreak(BlockBreakEvent e) {
        Player p = e.getPlayer();
        if (e.isCancelled() || shardToolProcessing.contains(p.getUniqueId())) return;
        ItemStack tool = p.getInventory().getItemInMainHand();
        if (!tool.hasItemMeta()) return;
        ItemMeta meta = tool.getItemMeta();
        String id = meta.getPersistentDataContainer().get(new NamespacedKey(plugin, "munchy_special_tool"), PersistentDataType.STRING);
        if (id == null) return;

        Set<Block> extra = new LinkedHashSet<>();
        Block origin = e.getBlock();
        if (id.equals("shard_axe")) {
            if (!origin.getType().name().endsWith("_LOG") && !origin.getType().name().endsWith("_WOOD") && !origin.getType().name().endsWith("_STEM") && !origin.getType().name().endsWith("_HYPHAE")) return;
            Queue<Block> queue = new ArrayDeque<>();
            Set<Block> seen = new HashSet<>();
            queue.add(origin); seen.add(origin);
            while (!queue.isEmpty() && seen.size() < 128) {
                Block b = queue.remove();
                for (int x=-1; x<=1; x++) for (int y=-1; y<=1; y++) for (int z=-1; z<=1; z++) {
                    if (x==0 && y==0 && z==0) continue;
                    Block n = b.getRelative(x,y,z); String t = n.getType().name();
                    if ((t.endsWith("_LOG") || t.endsWith("_WOOD") || t.endsWith("_STEM") || t.endsWith("_HYPHAE")) && seen.add(n)) queue.add(n);
                }
            }
            extra.addAll(seen); extra.remove(origin);
        } else {
            if (!id.equals("shard_silk_pick") && !id.equals("shard_fortune_pick") && !id.equals("shard_shovel")) return;
            Vector dir = p.getLocation().getDirection();
            boolean xAxis = Math.abs(dir.getX()) > Math.abs(dir.getZ());
            for (int a=-1; a<=1; a++) for (int b=-1; b<=1; b++) {
                if (a==0 && b==0) continue;
                extra.add(origin.getRelative(xAxis ? a : b, xAxis ? b : 0, xAxis ? 0 : a));
            }
        }

        // Extra BlockBreakEvents are fired below so protection plugins can inspect each block.
        // Guard this player's special-tool handler to prevent those events recursively starting another 3x3.
        shardToolProcessing.add(p.getUniqueId());
        try {
            int broken = 1;
            for (Block b : extra) {
                if (b.getType().isAir() || b.getType().getHardness() < 0 || b.getState() instanceof InventoryHolder || b.getType().name().contains("SPAWNER")) continue;
                BlockBreakEvent extraEvent = new BlockBreakEvent(b, p);
                Bukkit.getPluginManager().callEvent(extraEvent);
                if (extraEvent.isCancelled() || b.getType().isAir()) continue;

                // Calculate drops with the actual tool so Silk Touch and Fortune are honoured.
                // The recursion guard is already active before this event is dispatched.
                if (extraEvent.isDropItems()) {
                    for (ItemStack drop : b.getDrops(tool)) {
                        if (drop != null && drop.getType() != Material.AIR && drop.getAmount() > 0) {
                            b.getWorld().dropItemNaturally(b.getLocation().add(0.5, 0.5, 0.5), drop);
                        }
                    }
                }
                int exp = extraEvent.getExpToDrop();
                b.setType(Material.AIR, false);
                if (exp > 0) b.getWorld().spawn(b.getLocation().add(0.5, 0.5, 0.5), org.bukkit.entity.ExperienceOrb.class).setExperience(exp);
                broken++;
            }
            int used = meta.getPersistentDataContainer().getOrDefault(new NamespacedKey(plugin, "munchy_tool_damage"), PersistentDataType.INTEGER, 0) + broken;
            if (used >= 2500) {
                p.getInventory().setItemInMainHand(null);
                p.playSound(p.getLocation(), Sound.ENTITY_ITEM_BREAK, 1, 1);
                p.sendMessage("§cYour shard tool has broken.");
            } else {
                meta.getPersistentDataContainer().set(new NamespacedKey(plugin, "munchy_tool_damage"), PersistentDataType.INTEGER, used);
                List<String> lore = new ArrayList<>(meta.hasLore() ? meta.getLore() : List.of());
                lore.removeIf(line -> ChatColor.stripColor(line).contains("Durability:"));
                lore.add("§7Durability: " + (2500-used) + "/2500");
                meta.setLore(lore);
                tool.setItemMeta(meta);
            }
        } finally {
            shardToolProcessing.remove(p.getUniqueId());
        }
    }

    private void dropDrillItems(Location location, ItemStack stack) {
        int remaining = stack.getAmount();
        for (org.bukkit.entity.Entity entity : location.getWorld().getNearbyEntities(location, 4.5, 4.5, 4.5)) {
            if (!(entity instanceof org.bukkit.entity.Item item)) continue;
            ItemStack existing = item.getItemStack();
            if (!existing.isSimilar(stack) || existing.getAmount() >= existing.getMaxStackSize()) continue;
            int moved = Math.min(remaining, existing.getMaxStackSize() - existing.getAmount());
            existing.setAmount(existing.getAmount() + moved);
            item.setItemStack(existing);
            remaining -= moved;
            if (remaining <= 0) return;
        }
        while (remaining > 0) {
            int amount = Math.min(stack.getMaxStackSize(), remaining);
            ItemStack part = stack.clone();
            part.setAmount(amount);
            location.getWorld().dropItemNaturally(location, part);
            remaining -= amount;
        }
    }

    @EventHandler public void onDrillBreak(BlockBreakEvent e) {
        Player p = e.getPlayer();
        if (e.isCancelled() || drilling.contains(p.getUniqueId())) return;
        ItemStack tool = p.getInventory().getItemInMainHand();
        if (tool.getType() != Material.NETHERITE_PICKAXE || !tool.hasItemMeta()
                || !"§5Shard Drill".equals(tool.getItemMeta().getDisplayName())) return;
        Block origin = e.getBlock();
        if (origin.getType().isAir() || origin.getType().getHardness() < 0) return;

        drilling.add(p.getUniqueId());
        try {
            e.setDropItems(false);
            Location originDrop = origin.getLocation().add(0.5, 0.5, 0.5);
            for (ItemStack drop : origin.getDrops(tool)) {
                if (drop != null && !drop.getType().isAir() && drop.getAmount() > 0) dropDrillItems(originDrop, drop);
            }

            int damage = 1;
            // The drill always clears the horizontal X/Z plane, never a wall-facing plane.
            for (int x = -1; x <= 1; x++) {
                for (int z = -1; z <= 1; z++) {
                    if (x == 0 && z == 0) continue;
                    Block block = origin.getRelative(x, 0, z);
                    if (block.getType().isAir() || block.getType().getHardness() < 0
                            || block.getState() instanceof InventoryHolder || block.getType().name().contains("SPAWNER")) continue;
                    BlockBreakEvent extra = new BlockBreakEvent(block, p);
                    Bukkit.getPluginManager().callEvent(extra);
                    if (extra.isCancelled() || block.getType().isAir()) continue;
                    if (extra.isDropItems()) {
                        Location at = block.getLocation().add(0.5, 0.5, 0.5);
                        for (ItemStack drop : block.getDrops(tool)) {
                            if (drop != null && !drop.getType().isAir() && drop.getAmount() > 0) dropDrillItems(at, drop);
                        }
                    }
                    int exp = extra.getExpToDrop();
                    block.setType(Material.AIR, false);
                    if (exp > 0) block.getWorld().spawn(block.getLocation().add(0.5, 0.5, 0.5),
                            org.bukkit.entity.ExperienceOrb.class).setExperience(exp);
                    damage++;
                }
            }

            ItemMeta drillMeta = tool.getItemMeta();
            NamespacedKey drillKey = new NamespacedKey(plugin, "shard_drill_damage");
            int used = drillMeta.getPersistentDataContainer().getOrDefault(drillKey, PersistentDataType.INTEGER, 0) + damage;
            if (used >= 2500) {
                p.getInventory().setItemInMainHand(null);
                p.playSound(p.getLocation(), Sound.ENTITY_ITEM_BREAK, 1, 1);
                p.sendMessage("§cYour shard drill has broken.");
            } else {
                drillMeta.getPersistentDataContainer().set(drillKey, PersistentDataType.INTEGER, used);
                drillMeta.setLore(List.of("§7Mines a 3x3 area upwards", "§7Durability: " + (2500 - used) + "/2500", "§dMunchySMP special tool"));
                tool.setItemMeta(drillMeta);
            }
            p.spawnParticle(Particle.PORTAL, origin.getLocation().add(.5, .5, .5), 12, .3, .3, .3, .05);
        } finally {
            drilling.remove(p.getUniqueId());
        }
    }
}
