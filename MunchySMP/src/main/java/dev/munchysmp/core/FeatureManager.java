package dev.munchysmp.core;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.BanList;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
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
    private final Map<UUID, Boolean> staffMode = new HashMap<>();
    private final Set<UUID> frozen = new HashSet<>();
    private final Set<UUID> vanished = new HashSet<>();
    private final Set<UUID> drilling = new HashSet<>();
    private final Set<UUID> afk = new HashSet<>();
    private final Map<UUID, Scoreboard> scoreboards = new HashMap<>();
    private final File hourlyFile;
    private final YamlConfiguration hourlyData;
    private final Map<UUID, String> ranks = new HashMap<>();
    private final Map<UUID, org.bukkit.permissions.PermissionAttachment> attachments = new HashMap<>();
    private final Map<UUID, List<String>> suspicious = new HashMap<>();
    private final File rankFile, susFile, punishmentFile;
    private final YamlConfiguration rankData, susData, punishments;
    private final Map<Integer, ShopEntry> shopSlots = new HashMap<>();
    private final Map<UUID, Long> mutedUntil = new ConcurrentHashMap<>();
    private final File afkShardFile;
    private final YamlConfiguration afkShardData;
    private final File shardFile;
    private final YamlConfiguration shardData;

    private record ShopEntry(Material material, double price) {}

    public FeatureManager(MunchySMP plugin) {
        this.plugin = plugin;
        rankFile = new File(plugin.getDataFolder(), "ranks.yml");
        susFile = new File(plugin.getDataFolder(), "sus.yml");
        punishmentFile = new File(plugin.getDataFolder(), "punishments.yml");
        hourlyFile = new File(plugin.getDataFolder(), "hourly-keys.yml");
        hourlyData = load(hourlyFile);
        afkShardFile = new File(plugin.getDataFolder(), "afk-shards.yml");
        afkShardData = load(afkShardFile);
        shardFile = new File(plugin.getDataFolder(), "shards.yml");
        shardData = load(shardFile);
        rankData = load(rankFile); susData = load(susFile); punishments = load(punishmentFile);
        for (String key : rankData.getKeys(false)) {
            try { ranks.put(UUID.fromString(key), rankData.getString(key, "default")); } catch (IllegalArgumentException ignored) {}
        }
        for (String key : susData.getKeys(false)) suspicious.put(UUID.fromString(key), new ArrayList<>(susData.getStringList(key)));
        ConfigurationSection muteSection = punishments.getConfigurationSection("muted-until");
        if (muteSection != null) for (String key : muteSection.getKeys(false)) {
            try { long expiry = muteSection.getLong(key); if (expiry > System.currentTimeMillis()) mutedUntil.put(UUID.fromString(key), expiry); } catch (IllegalArgumentException ignored) { }
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, () -> { for (Player online : Bukkit.getOnlinePlayers()) { grantHourlyKey(online); updateScoreboard(online); rewardAfkArea(online); } }, 20L, 20L);
    }

    private YamlConfiguration load(File f) {
        if (!f.exists()) try { plugin.getDataFolder().mkdirs(); f.createNewFile(); } catch (IOException e) { plugin.getLogger().warning(e.getMessage()); }
        return YamlConfiguration.loadConfiguration(f);
    }
    private void save(YamlConfiguration y, File f) { try { y.save(f); } catch (IOException e) { plugin.getLogger().severe(e.getMessage()); } }
    private boolean allowed(CommandSender s, String perm) { if (s.hasPermission(perm) || s.hasPermission("munchysmp.owner") || s.hasPermission("munchysmp.admin") || s.isOp()) return true; s.sendMessage(plugin.message("&cYou don't have permission.")); return false; }
    private ItemStack item(Material m, String name, String... lore) { ItemStack i = new ItemStack(m); ItemMeta meta=i.getItemMeta(); meta.setDisplayName(MunchySMP.color(name)); meta.setLore(Arrays.stream(lore).flatMap(line -> Arrays.stream(line.split("\\n"))).map(MunchySMP::color).toList()); i.setItemMeta(meta); return i; }

    public void applyRank(Player p) {
        String rank = ranks.getOrDefault(p.getUniqueId(), "default");
        org.bukkit.permissions.PermissionAttachment old = attachments.remove(p.getUniqueId());
        if (old != null) p.removeAttachment(old);
        org.bukkit.permissions.PermissionAttachment attachment = p.addAttachment(plugin);
        attachment.setPermission("munchysmp.member", true);
        switch (rank.toLowerCase(Locale.ROOT)) {
            case "owner" -> { attachment.setPermission("munchysmp.owner", true); attachment.setPermission("munchysmp.admin", true); attachment.setPermission("munchysmp.rank", true); attachment.setPermission("munchysmp.staff", true); attachment.setPermission("munchysmp.mod", true); }
            case "admin" -> { attachment.setPermission("munchysmp.admin", true); attachment.setPermission("munchysmp.rank", true); attachment.setPermission("munchysmp.staff", true); attachment.setPermission("munchysmp.mod", true); }
            case "moderator", "mod" -> { attachment.setPermission("munchysmp.mod", true); attachment.setPermission("munchysmp.staff", true); }
            case "helper" -> attachment.setPermission("munchysmp.helper", true);
        }
        attachments.put(p.getUniqueId(), attachment);
        // Permissions are granted by rank-specific permission nodes in plugin.yml; OP remains independently powerful.
        p.setDisplayName(p.getName());
        p.setPlayerListName(MunchySMP.color(switch(rank.toLowerCase(Locale.ROOT)) { case "owner" -> "&4[OWNER] "; case "admin" -> "&c[ADMIN] "; case "moderator", "mod" -> "&5[MOD] "; case "helper" -> "&a[HELPER] "; default -> "&7"; }) + p.getName());
    }

    @EventHandler public void onJoin(PlayerJoinEvent e) { applyRank(e.getPlayer()); grantHourlyKey(e.getPlayer()); updateScoreboard(e.getPlayer()); }
    private void grantHourlyKey(Player p) {
        long hour = System.currentTimeMillis() / 3_600_000L;
        String key = p.getUniqueId().toString();
        if (hourlyData.getLong(key, -1L) < hour) {
            p.getInventory().addItem(CrateCommand.createKey());
            p.sendMessage(plugin.message("&aYou received your hourly Common Crate key!"));
            hourlyData.set(key, hour); save(hourlyData, hourlyFile);
        }
    }
    private void updateScoreboard(Player p) {
        Scoreboard board = scoreboards.computeIfAbsent(p.getUniqueId(), id -> Bukkit.getScoreboardManager().getNewScoreboard());
        Objective objective = board.getObjective("munchy");
        if (objective == null) objective = board.registerNewObjective("munchy", Criteria.DUMMY, MunchySMP.color("&5&lMUNCHYSMP"));
        objective.setDisplaySlot(DisplaySlot.SIDEBAR);
        for (String old : new HashSet<>(board.getEntries())) board.resetScores(old);
        int kills=p.getStatistic(Statistic.PLAYER_KILLS), deaths=p.getStatistic(Statistic.DEATHS);
        double kdr=deaths==0?kills:kills/(double)deaths;
        objective.getScore("§dMoney: §f"+plugin.money(plugin.economy().balance(p))).setScore(7);
        objective.getScore("§cKills: §f"+kills).setScore(6);
        objective.getScore("§cDeaths: §f"+deaths).setScore(5);
        objective.getScore("§eKDR: §f"+String.format(Locale.US,"%.2f",kdr)).setScore(4);
        objective.getScore("§aPlaytime: §f"+(p.getStatistic(Statistic.PLAY_ONE_MINUTE)/1200)+"m").setScore(3);
        objective.getScore("§fOnline: §f"+Bukkit.getOnlinePlayers().size()).setScore(2);
        objective.getScore("§7Status: "+(afk.contains(p.getUniqueId())?"§cAFK":"§aActive")).setScore(1);
        p.setScoreboard(board);
    }

    private boolean afkCommand(CommandSender sender, String[] args) {
        if (!(sender instanceof Player p)) { sender.sendMessage(plugin.message("&cPlayers only.")); return true; }
        String sub = args.length == 0 ? "toggle" : args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("pos1") || sub.equals("pos2")) {
            if (!allowed(sender, "munchysmp.admin")) return true;
            Location l = p.getLocation();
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
        if (sub.equals("info")) { p.sendMessage(plugin.message("&eAFK shard area: &f" + (plugin.getConfig().contains("afk-area.pos1.world") && plugin.getConfig().contains("afk-area.pos2.world") ? "configured" : "not configured") + "&e. Reward: &f" + plugin.getConfig().getInt("afk-area.shards", 1) + " shards every " + Math.max(1, plugin.getConfig().getInt("afk-area.interval-seconds", 300) / 60) + " minutes.")); return true; }
        if (!afk.add(p.getUniqueId())) afk.remove(p.getUniqueId());
        p.sendMessage("§dAFK mode " + (afk.contains(p.getUniqueId()) ? "§aenabled" : "§cdisabled")); updateScoreboard(p); return true;
    }

    private void rewardAfkArea(Player p) {
        String id = p.getUniqueId().toString();
        if (!plugin.getConfig().getBoolean("afk-area.enabled", false) || !plugin.getConfig().contains("afk-area.pos1.world") || !plugin.getConfig().contains("afk-area.pos2.world")) {
            resetAfkTimer(id);
            return;
        }
        Location a = readAfkCorner("pos1"), b = readAfkCorner("pos2"), l = p.getLocation();
        if (a == null || b == null || !Objects.equals(a.getWorld(), b.getWorld()) || !Objects.equals(a.getWorld(), l.getWorld())) {
            resetAfkTimer(id);
            return;
        }
        boolean inside = l.getX() >= Math.min(a.getX(), b.getX()) && l.getX() <= Math.max(a.getX(), b.getX()) + 1
                && l.getY() >= Math.min(a.getY(), b.getY()) && l.getY() <= Math.max(a.getY(), b.getY()) + 1
                && l.getZ() >= Math.min(a.getZ(), b.getZ()) && l.getZ() <= Math.max(a.getZ(), b.getZ()) + 1;
        if (!inside || p.isDead() || p.getGameMode() != GameMode.SURVIVAL) { resetAfkTimer(id); return; }
        long now = System.currentTimeMillis(), interval = Math.max(60, plugin.getConfig().getLong("afk-area.interval-seconds", 300)) * 1000L;
        if (!afkShardData.contains(id)) { afkShardData.set(id, now); save(afkShardData, afkShardFile); return; }
        long last = afkShardData.getLong(id);
        if (now - last < interval) return;
        long amount = Math.max(1, plugin.getConfig().getLong("afk-area.shards", 1));
        // Reload the shared shard file before writing. GameplaySystems also updates
        // shards.yml, so saving this manager's startup snapshot could overwrite newer balances.
        YamlConfiguration latestShards = YamlConfiguration.loadConfiguration(shardFile);
        latestShards.set(id, latestShards.getLong(id, 0) + amount);
        save(latestShards, shardFile);
        afkShardData.set(id, now); save(afkShardData, afkShardFile);
        p.sendMessage(plugin.message("&dYou earned " + amount + " AFK shards! Total: " + latestShards.getLong(id)));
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
            case "setrank" -> {
                if (!allowed(sender,"munchysmp.rank")) return true;
                if (args.length<2) { sender.sendMessage("§e/setrank <player> <owner|admin|moderator|helper|default>"); return true; }
                OfflinePlayer target=Bukkit.getOfflinePlayer(args[0]); String rank=args[1].toLowerCase(Locale.ROOT);
                if (!Set.of("owner","admin","moderator","mod","helper","default").contains(rank)) { sender.sendMessage("§cUnknown rank."); return true; }
                ranks.put(target.getUniqueId(),rank); rankData.set(target.getUniqueId().toString(),rank); save(rankData,rankFile);
                if(target.isOnline()) applyRank(target.getPlayer()); sender.sendMessage("§aSet "+target.getName()+"'s rank to "+rank+"."); return true;
            }
            case "delrank" -> { if(!allowed(sender,"munchysmp.rank"))return true; if(args.length!=1){sender.sendMessage("§e/delrank <player>");return true;} OfflinePlayer t=Bukkit.getOfflinePlayer(args[0]); ranks.remove(t.getUniqueId());rankData.set(t.getUniqueId().toString(),null);save(rankData,rankFile);if(t.isOnline())applyRank(t.getPlayer());sender.sendMessage("§aRank reset to default.");return true; }
            case "rank" -> { if(args.length==0 && sender instanceof Player p) args=new String[]{p.getName()}; if(args.length!=1){sender.sendMessage("§e/rank <player>");return true;} OfflinePlayer t=Bukkit.getOfflinePlayer(args[0]);sender.sendMessage("§e"+t.getName()+" rank: §f"+ranks.getOrDefault(t.getUniqueId(),"default"));return true; }
            case "staffmode" -> { if(!allowed(sender,"munchysmp.staff"))return true;if(!(sender instanceof Player p))return true;boolean on=!staffMode.getOrDefault(p.getUniqueId(),false);staffMode.put(p.getUniqueId(),on);p.sendMessage("§dStaff mode "+(on?"§aenabled":"§cdisabled"));if(on){p.getInventory().addItem(item(Material.COMPASS,"&dPlayer Teleport","&7Right-click a player to investigate"));p.getInventory().addItem(item(Material.BOOK,"&dStaff Tools","&7Use moderation commands"));p.setAllowFlight(true);p.setFlying(true);}else{p.setAllowFlight(p.getGameMode()==GameMode.CREATIVE||p.getGameMode()==GameMode.SPECTATOR);p.setFlying(false);}return true; }
            case "vanish" -> { if(!allowed(sender,"munchysmp.staff"))return true;if(!(sender instanceof Player p))return true;boolean hide=vanished.add(p.getUniqueId());if(!hide)vanished.remove(p.getUniqueId());for(Player viewer:Bukkit.getOnlinePlayers())if(viewer!=p){if(hide)viewer.hidePlayer(plugin,p);else viewer.showPlayer(plugin,p);}p.sendMessage("§dVanish "+(hide?"§aenabled":"§cdisabled"));return true; }
            case "freeze" -> { if(!allowed(sender,"munchysmp.mod"))return true;if(args.length!=1){sender.sendMessage("§e/freeze <player>");return true;}Player t=Bukkit.getPlayerExact(args[0]);if(t==null){sender.sendMessage("§cPlayer not online.");return true;}frozen.add(t.getUniqueId());t.sendMessage("§cYou have been frozen by staff. Do not disconnect.");sender.sendMessage("§aFroze "+t.getName());return true; }
            case "unfreeze" -> { if(!allowed(sender,"munchysmp.mod"))return true;if(args.length!=1)return true;Player t=Bukkit.getPlayerExact(args[0]);if(t!=null){frozen.remove(t.getUniqueId());t.sendMessage("§aYou have been unfrozen.");}return true; }
            case "sus" -> { if(!allowed(sender,"munchysmp.admin"))return true;if(args.length==0){sender.sendMessage("§dSuspicious players:");if(suspicious.isEmpty())sender.sendMessage("§7No players flagged.");for(var entry:suspicious.entrySet()){OfflinePlayer target=Bukkit.getOfflinePlayer(entry.getKey());sender.sendMessage("§e- "+target.getName()+" §7("+entry.getValue().size()+" flags) §f/sus "+target.getName());}return true;}if(args[0].equalsIgnoreCase("clear")&&args.length>1){OfflinePlayer target=Bukkit.getOfflinePlayer(args[1]);suspicious.remove(target.getUniqueId());susData.set(target.getUniqueId().toString(),null);save(susData,susFile);sender.sendMessage("§aCleared flags.");return true;}if(args[0].equalsIgnoreCase("tp")&&args.length>1){OfflinePlayer target=Bukkit.getOfflinePlayer(args[1]);if(sender instanceof Player p&&target.isOnline())p.teleport(target.getPlayer());else sender.sendMessage("§cPlayer is not online or you are console.");return true;}if(args[0].equalsIgnoreCase("review")&&args.length>1){OfflinePlayer target=Bukkit.getOfflinePlayer(args[1]);List<String> flags=suspicious.computeIfAbsent(target.getUniqueId(),k->new ArrayList<>());flags.add(System.currentTimeMillis()+": Reviewed by "+sender.getName());susData.set(target.getUniqueId().toString(),flags);save(susData,susFile);sender.sendMessage("§aMarked "+target.getName()+" as reviewed.");return true;}OfflinePlayer target=Bukkit.getOfflinePlayer(args[0]);sender.sendMessage("§dFlags for "+target.getName()+":");for(String flag:suspicious.getOrDefault(target.getUniqueId(),List.of()))sender.sendMessage("§7- "+flag);return true; }
            case "ban", "tempban", "kick", "mute", "tempmute", "unban", "unmute", "warn", "history" -> { if(!allowed(sender,"munchysmp.mod"))return true;return punishment(sender,cmd,args); }
            case "staffchat" -> { if(!allowed(sender,"munchysmp.staff"))return true;if(args.length==0){sender.sendMessage("§e/staffchat <message>");return true;}String msg=String.join(" ",args);String line="§5[STAFF] §d"+sender.getName()+"§7: §f"+msg;for(Player p:Bukkit.getOnlinePlayers())if(p.hasPermission("munchysmp.staff")||p.isOp())p.sendMessage(line);return true; }
            case "invsee" -> { if(!allowed(sender,"munchysmp.mod"))return true;if(!(sender instanceof Player p)||args.length!=1)return true;Player t=Bukkit.getPlayerExact(args[0]);if(t==null){p.sendMessage("§cPlayer not online.");return true;}p.openInventory(t.getInventory());return true; }
            case "enderchest" -> { if(!allowed(sender,"munchysmp.mod"))return true;if(!(sender instanceof Player p)||args.length!=1)return true;Player t=Bukkit.getPlayerExact(args[0]);if(t==null)return true;p.openInventory(t.getEnderChest());return true; }
            case "shop" -> { if(!(sender instanceof Player p))return true;openShop(p);return true; }
            case "afk" -> { return afkCommand(sender, args); }
            case "spawn" -> { if(!(sender instanceof Player p))return true;World world=Bukkit.getWorlds().get(0);p.teleport(world.getSpawnLocation());p.sendMessage("§aTeleported to spawn.");return true; }
            case "sharddrill" -> { if(!allowed(sender,"munchysmp.admin"))return true;if(!(sender instanceof Player p))return true;ItemStack drill=new ItemStack(Material.NETHERITE_PICKAXE);ItemMeta meta=drill.getItemMeta();meta.setDisplayName("§5Shard Drill");meta.setLore(List.of("§7Mines a 3x3 area", "§7Durability: 2500", "§dMunchySMP special tool"));meta.setUnbreakable(true);meta.getPersistentDataContainer().set(new NamespacedKey(plugin, "shard_drill_damage"), PersistentDataType.INTEGER, 0);meta.addEnchant(Enchantment.EFFICIENCY,5,true);meta.addEnchant(Enchantment.UNBREAKING,3,true);drill.setItemMeta(meta);p.getInventory().addItem(drill);p.sendMessage("§aShard Drill given.");return true; }
            default -> { return false; }
        }
    }

    private boolean punishment(CommandSender sender, String cmd, String[] a) {
        if (a.length < 1) { sender.sendMessage("§e/" + cmd + " <player> [duration] [reason]"); return true; }
        String name = a[0];
        OfflinePlayer target = Bukkit.getOfflinePlayer(name);
        String path = target.getUniqueId().toString();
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

    private void openShop(Player p) { Inventory inv=Bukkit.createInventory(null,54,MunchySMP.color("&5MunchySMP Shop"));Material[] cats={Material.NETHERITE_SWORD,Material.REDSTONE,Material.COOKED_BEEF,Material.BRICKS,Material.BAMBOO,Material.DIAMOND_PICKAXE};String[] names={"PvP Gear","Redstone","Food","Building","Farming","Mining"};for(int i=0;i<6;i++)inv.setItem(10+i*2,item(cats[i],"&d"+names[i],"&7Click to browse"));inv.setItem(49,item(Material.GOLD_INGOT,"&6Your Balance","&f"+plugin.money(plugin.economy().balance(p))));p.openInventory(inv); }
    @EventHandler public void onInventoryClick(InventoryClickEvent e) { if(!(e.getWhoClicked() instanceof Player p))return;String title=e.getView().getTitle();if(!title.equals(MunchySMP.color("&5MunchySMP Shop"))&&!title.startsWith(MunchySMP.color("&5Shop: ")))return;e.setCancelled(true);ItemStack clicked=e.getCurrentItem();if(clicked==null||!clicked.hasItemMeta())return;String n=ChatColor.stripColor(clicked.getItemMeta().getDisplayName());if(title.startsWith(MunchySMP.color("&5Shop: "))){buy(p,clicked.getType());return;}Material[] products=switch(n){case "PvP Gear"->new Material[]{Material.DIAMOND_SWORD,Material.DIAMOND_CHESTPLATE,Material.BOW,Material.ARROW,Material.GOLDEN_APPLE};case "Redstone"->new Material[]{Material.HOPPER,Material.PISTON,Material.OBSERVER,Material.REPEATER,Material.REDSTONE_BLOCK};case "Food"->new Material[]{Material.COOKED_BEEF,Material.GOLDEN_CARROT,Material.BREAD,Material.GOLDEN_APPLE};case "Building"->new Material[]{Material.OBSIDIAN,Material.STONE,Material.GLASS,Material.OAK_PLANKS};case "Farming"->new Material[]{Material.BAMBOO,Material.KELP,Material.CACTUS,Material.WHEAT_SEEDS};case "Mining"->new Material[]{Material.IRON_INGOT,Material.GOLD_INGOT,Material.DIAMOND,Material.COAL};default->null;};if(products==null){for(Material m:Material.values())if(m.name().equalsIgnoreCase(n.replace(' ','_'))){buy(p,m);return;}return;}Inventory sub=Bukkit.createInventory(null,54,MunchySMP.color("&5Shop: &d"+n));int slot=10;for(Material m:products){double price=plugin.getConfig().getDouble("shop.buy."+m.name().toLowerCase(Locale.ROOT),defaultPrice(m));ItemStack it=item(m,"&d"+pretty(m),"&7Price: &f"+plugin.money(price),"&eClick to buy 1");sub.setItem(slot,it);slot+=2;}p.openInventory(sub); }
    private String pretty(Material m){String s=m.name().toLowerCase(Locale.ROOT).replace('_',' ');return Character.toUpperCase(s.charAt(0))+s.substring(1);}
    private double defaultPrice(Material m){return switch(m){case DIAMOND_SWORD->15000;case DIAMOND_CHESTPLATE->25000;case HOPPER->5000;case OBSIDIAN->500;case COOKED_BEEF->100;case GOLDEN_CARROT->150;case BAMBOO->25;case KELP->20;case DIAMOND->2000;default->250;};}
    private void buy(Player p,Material m){double price=plugin.getConfig().getDouble("shop.buy."+m.name().toLowerCase(Locale.ROOT),defaultPrice(m));if(!plugin.economy().withdraw(p,price)){p.sendMessage("§cNot enough money. Price: "+plugin.money(price));return;}Map<Integer,ItemStack> overflow=p.getInventory().addItem(new ItemStack(m));overflow.values().forEach(it->p.getWorld().dropItemNaturally(p.getLocation(),it));p.sendMessage("§aPurchased "+pretty(m)+" for "+plugin.money(price));}

    @EventHandler public void onMove(PlayerMoveEvent e){Player p=e.getPlayer();if(frozen.contains(p.getUniqueId())&&e.getTo()!=null&&(e.getFrom().getX()!=e.getTo().getX()||e.getFrom().getZ()!=e.getTo().getZ())){e.setTo(e.getFrom());return;}if(e.getTo()==null||p.isFlying()||p.isInsideVehicle()||p.getGameMode()!=GameMode.SURVIVAL)return;double dx=e.getTo().getX()-e.getFrom().getX(),dz=e.getTo().getZ()-e.getFrom().getZ();if(dx*dx+dz*dz>4.0&&p.getVelocity().getY()>=-0.1){flag(p,"Unusual horizontal movement (review only)");}}
    private void flag(Player p,String why){List<String> list=suspicious.computeIfAbsent(p.getUniqueId(),k->new ArrayList<>());if(list.size()>100)list.remove(0);list.add(System.currentTimeMillis()+": "+why);susData.set(p.getUniqueId().toString(),list);save(susData,susFile);for(Player staff:Bukkit.getOnlinePlayers())if(staff.isOp()||staff.hasPermission("munchysmp.admin"))staff.sendMessage("§c[SUS] §e"+p.getName()+" §7- "+why);}

    @EventHandler public void onDrillBreak(BlockBreakEvent e){Player p=e.getPlayer();if(e.isCancelled()||drilling.contains(p.getUniqueId()))return;ItemStack tool=p.getInventory().getItemInMainHand();if(tool.getType()!=Material.NETHERITE_PICKAXE||!tool.hasItemMeta()||!"§5Shard Drill".equals(tool.getItemMeta().getDisplayName()))return;Block origin=e.getBlock();if(origin.getType().isAir()||origin.getType().getHardness()<0)return;drilling.add(p.getUniqueId());e.setDropItems(true);int damage=1;Vector direction=p.getLocation().getDirection();boolean xAxis=Math.abs(direction.getX())>Math.abs(direction.getZ());for(int a=-1;a<=1;a++)for(int b=-1;b<=1;b++){if(a==0&&b==0)continue;Block block=origin.getRelative(xAxis?a: b, xAxis?b:0, xAxis?0:a);if(block.getType().isAir()||block.getType().getHardness()<0||block.getState() instanceof org.bukkit.inventory.InventoryHolder||block.getType().name().contains("SPAWNER"))continue;BlockBreakEvent extra=new BlockBreakEvent(block,p);Bukkit.getPluginManager().callEvent(extra);if(!extra.isCancelled()){block.breakNaturally(tool);damage++;}}ItemMeta drillMeta=tool.getItemMeta();NamespacedKey drillKey=new NamespacedKey(plugin, "shard_drill_damage");int used=drillMeta.getPersistentDataContainer().getOrDefault(drillKey, PersistentDataType.INTEGER, 0)+damage; if(used>=2500){p.getInventory().setItemInMainHand(null);p.playSound(p.getLocation(),Sound.ENTITY_ITEM_BREAK,1,1);}else{drillMeta.getPersistentDataContainer().set(drillKey,PersistentDataType.INTEGER,used);drillMeta.setLore(List.of("§7Mines a 3x3 area", "§7Durability: "+(2500-used)+"/2500", "§dMunchySMP special tool"));tool.setItemMeta(drillMeta);}p.spawnParticle(Particle.PORTAL,origin.getLocation().add(.5,.5,.5),12,.3,.3,.3,.05);drilling.remove(p.getUniqueId());}
}
