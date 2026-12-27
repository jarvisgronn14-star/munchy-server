package dev.munchysmp.core;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.entity.EntityType;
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
    private final RewardShulkerManager rewardShulkers;
    private final Map<UUID, Boolean> staffMode = new HashMap<>();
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

    public FeatureManager(MunchySMP plugin, RewardShulkerManager rewardShulkers) {
        this.plugin = plugin;
        this.rewardShulkers = rewardShulkers;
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
        Bukkit.getScheduler().runTaskTimer(plugin, () -> { for (Player online : Bukkit.getOnlinePlayers()) { grantHourlyKey(online); updateScoreboard(online); rewardAfkArea(online); updatePlayerListName(online); } }, 20L, 20L);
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
        p.setDisplayName("§f" + p.getName());
        updatePlayerListName(p);
    }

    @EventHandler public void onJoin(PlayerJoinEvent e) {
        Player joining = e.getPlayer();
        applyRank(joining);
        for (UUID hiddenId : vanished) {
            Player hidden = Bukkit.getPlayer(hiddenId);
            if (hidden != null && hidden != joining) joining.hidePlayer(plugin, hidden);
        }
        if (vanished.contains(joining.getUniqueId())) for (Player viewer : Bukkit.getOnlinePlayers()) if (viewer != joining) viewer.hidePlayer(plugin, joining);
        CrateManager.migrateLegacyKeys(plugin, joining);
        grantHourlyKey(joining); updateScoreboard(joining);
    }
    private void grantHourlyKey(Player p) {
        long hour = System.currentTimeMillis() / 3_600_000L;
        String key = p.getUniqueId().toString();
        if (hourlyData.getLong(key, -1L) < hour) {
            CrateManager.addKey(plugin, p.getUniqueId(), "common", 1);
            p.sendMessage(plugin.message("&aYou received 1 Common Crate key! Use /crates to claim a reward."));
            hourlyData.set(key, hour); save(hourlyData, hourlyFile);
        }
    }
    private String rankPrefix(String rank) {
        return switch (rank.toLowerCase(Locale.ROOT)) {
            case "owner" -> "§4[OWNER] ";
            case "admin" -> "§c[ADMIN] ";
            case "moderator", "mod" -> "§5[MOD] ";
            case "helper" -> "§a[HELPER] ";
            case "vip" -> "§6[VIP] ";
            case "elite" -> "§b[ELITE] ";
            case "prime" -> "§d[PRIME] ";
            case "pig" -> "§e[PIG] ";
            case "pig+" -> "§6[PIG+] ";
            default -> "§7";
        };
    }

    private void updatePlayerListName(Player p) {
        String rank = ranks.getOrDefault(p.getUniqueId(), "default");
        p.setPlayerListName(rankPrefix(rank) + "§f" + p.getName() + " §8(" + p.getPing() + "ms)");
        p.setDisplayName("§f" + p.getName());
    }

    private String currentRegion(Player p) {
        return switch (p.getWorld().getEnvironment()) {
            case NORMAL -> "Overworld";
            case NETHER -> "Nether";
            case THE_END -> "The End";
            default -> p.getWorld().getName();
        };
    }

    private void updateScoreboard(Player p) {
        Scoreboard board = scoreboards.computeIfAbsent(p.getUniqueId(), id -> Bukkit.getScoreboardManager().getNewScoreboard());
        Objective objective = board.getObjective("munchy");
        if (objective == null) objective = board.registerNewObjective("munchy", Criteria.DUMMY, MunchySMP.color("&5&lMUNCHYSMP"));
        objective.setDisplaySlot(DisplaySlot.SIDEBAR);
        for (String old : new HashSet<>(board.getEntries())) board.resetScores(old);
        int kills=p.getStatistic(Statistic.PLAYER_KILLS), deaths=p.getStatistic(Statistic.DEATHS);
        long ticks=p.getStatistic(Statistic.PLAY_ONE_MINUTE), minutes=ticks/1200;
        String playtime=String.format(Locale.US,"%dh %02dm",minutes/60,minutes%60);
        objective.getScore("§dMoney: §f"+plugin.money(plugin.economy().balance(p))).setScore(13);
        objective.getScore(" ").setScore(12);
        objective.getScore("§dShards: §f"+currentShards(p)).setScore(11);
        objective.getScore("  ").setScore(10);
        objective.getScore("§cKills: §f"+kills).setScore(9);
        objective.getScore("   ").setScore(8);
        objective.getScore("§cDeaths: §f"+deaths).setScore(7);
        objective.getScore("    ").setScore(6);
        objective.getScore("§aPlaytime: §f"+playtime).setScore(5);
        objective.getScore("     ").setScore(4);
        objective.getScore("§bPing: §f"+p.getPing()+"ms").setScore(3);
        objective.getScore("§bRegion: §f"+currentRegion(p)).setScore(2);
        objective.getScore("§7Status: "+(afk.contains(p.getUniqueId())?"§cAFK":"§aActive")).setScore(1);

        Objective below = board.getObjective("moneytag");
        if (below == null) below = board.registerNewObjective("moneytag", Criteria.DUMMY, "§f$");
        below.setDisplaySlot(DisplaySlot.BELOW_NAME);
        for (Player online : Bukkit.getOnlinePlayers()) {
            String teamName = "r" + online.getUniqueId().toString().replace("-", "").substring(0, 15);
            Team team = board.getTeam(teamName);
            if (team == null) team = board.registerNewTeam(teamName);
            team.setPrefix(rankPrefix(ranks.getOrDefault(online.getUniqueId(), "default")));
            if (!team.hasEntry(online.getName())) team.addEntry(online.getName());
            below.getScore(online.getName()).setScore((int)Math.max(0, Math.min(Integer.MAX_VALUE, Math.round(plugin.economy().balance(online)))));
        }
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
            case "remove" -> {
                if (!allowed(sender, "munchysmp.admin")) return true;
                if (args.length != 3 || !args[0].equalsIgnoreCase("keyall")) {
                    sender.sendMessage("§e/remove keyall <player> <crate>");
                    return true;
                }
                OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
                if (target.getUniqueId() == null) { sender.sendMessage("§cPlayer not found."); return true; }
                String tier = args[2].toLowerCase(Locale.ROOT).replace("_crate", "").replace("_key", "");
                if (!Set.of("common", "gold", "mythic", "amethyst").contains(tier)) {
                    sender.sendMessage("§cCrate must be common, gold, mythic, or amethyst.");
                    return true;
                }
                File keysFile = new File(plugin.getDataFolder(), "crate-keys.yml");
                YamlConfiguration keysData = YamlConfiguration.loadConfiguration(keysFile);
                String path = target.getUniqueId() + "." + tier;
                int removed = keysData.getInt(path, 0);
                keysData.set(path, 0);
                save(keysData, keysFile);
                sender.sendMessage("§aRemoved " + removed + " " + tier + " crate key(s) from " + target.getName() + ".");
                return true;
            }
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
            case "staffmode" -> {
                if(!allowed(sender,"munchysmp.staff"))return true;
                if(!(sender instanceof Player p))return true;
                boolean on=!staffMode.getOrDefault(p.getUniqueId(),false);
                staffMode.put(p.getUniqueId(),on);
                if (on) {
                    vanished.add(p.getUniqueId());
                    for (Player viewer : Bukkit.getOnlinePlayers()) if (viewer != p) viewer.hidePlayer(plugin,p);
                    p.getInventory().addItem(item(Material.COMPASS,"&dPlayer Teleport","&7Right-click a player to investigate"));
                    p.getInventory().addItem(item(Material.BOOK,"&dStaff Tools","&7Use moderation commands"));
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
            case "spawn" -> { if(!(sender instanceof Player p))return true;if(args.length>0&&args[0].equalsIgnoreCase("addshulker")){if(!allowed(sender,"munchysmp.admin"))return true;rewardShulkers.tag(p);return true;}World world=Bukkit.getWorlds().get(0);p.teleport(world.getSpawnLocation());p.sendMessage("§aTeleported to spawn. Staff can tag a filled shulker with /spawn addshulker.");return true; }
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

    private record ShopProduct(String id, Material material, long price, boolean shards, String display, Enchantment[] enchants, int[] levels, String special) {}
    private static final String SHOP_TITLE = MunchySMP.color("&5MunchySMP Shop");
    private String categoryTitle(String category) { return MunchySMP.color("&5Shop: &d" + category); }

    private void openShop(Player p) {
        Inventory inv = Bukkit.createInventory(null, 54, SHOP_TITLE);
        Material[] icons = {Material.TOTEM_OF_UNDYING, Material.REDSTONE, Material.BRICKS, Material.END_STONE, Material.NETHERRACK, Material.COOKED_BEEF, Material.AMETHYST_SHARD};
        String[] names = {"PvP", "Redstone", "Blocks", "End", "Nether", "Food", "Shards"};
        int[] slots = {10, 12, 14, 28, 30, 32, 34};
        for (int i=0;i<names.length;i++) inv.setItem(slots[i], item(icons[i], "&d&l"+names[i], "&7Click to browse this category"));
        inv.setItem(49,item(Material.GOLD_INGOT,"&6Your Balance","&f"+plugin.money(plugin.economy().balance(p)),"&dShards: &f"+currentShards(p)));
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
            case "Shards" -> {
                out.add(gear("shard_silk_pick",Material.DIAMOND_PICKAXE,1500,"Shard Pickaxe (Silk Touch)",new Enchantment[]{Enchantment.EFFICIENCY,Enchantment.UNBREAKING,Enchantment.MENDING,Enchantment.SILK_TOUCH},new int[]{5,3,1,1},"shard3x3"));
                out.add(gear("shard_fortune_pick",Material.DIAMOND_PICKAXE,1500,"Shard Pickaxe (Fortune III)",new Enchantment[]{Enchantment.EFFICIENCY,Enchantment.UNBREAKING,Enchantment.MENDING,Enchantment.FORTUNE},new int[]{5,3,1,3},"shard3x3"));
                out.add(gear("shard_shovel",Material.DIAMOND_SHOVEL,1300,"Shard Shovel",new Enchantment[]{Enchantment.EFFICIENCY,Enchantment.UNBREAKING,Enchantment.MENDING},new int[]{5,3,1},"shard3x3"));
                out.add(gear("shard_axe",Material.DIAMOND_AXE,1500,"Shard Axe",new Enchantment[]{Enchantment.EFFICIENCY,Enchantment.UNBREAKING,Enchantment.MENDING},new int[]{5,3,1},"treechop"));
                add(out,"common_key",Material.CHEST,100,true,"Common Crate Key"); add(out,"gold_key",Material.GOLD_BLOCK,500,true,"Gold Crate Key"); add(out,"mythic_key",Material.NETHERITE_BLOCK,1000,true,"Mythic Crate Key"); add(out,"amethyst_key",Material.AMETHYST_BLOCK,1500,true,"Amethyst Crate Key");
                spawner(out,"skeleton",EntityType.SKELETON,500); spawner(out,"cow",EntityType.COW,300); spawner(out,"pig",EntityType.PIG,300); spawner(out,"spider",EntityType.SPIDER,500); spawner(out,"creeper",EntityType.CREEPER,750); spawner(out,"blaze",EntityType.BLAZE,750); spawner(out,"iron_golem",EntityType.IRON_GOLEM,750); spawner(out,"zombie_piglin",EntityType.ZOMBIFIED_PIGLIN,1000);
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
        ItemMeta meta=stack.getItemMeta(); meta.setDisplayName(MunchySMP.color("&d"+product.display()));
        List<String> lore=new ArrayList<>(); lore.add("§7Price: §f"+product.price()+(product.shards()?" shards":""));
        for(int i=0;i<product.enchants().length;i++) lore.add("§7"+product.enchants()[i].getKey().getKey()+" " + product.levels()[i]);
        if(product.special().equals("shard3x3"))lore.add("§dMines a 3x3 area · 2,500 durability");
        if(product.special().equals("treechop"))lore.add("§dChops a whole tree · 2,500 durability");
        if(product.special().startsWith("spawner:"))lore.add("§7Place to spawn the selected mob");
        lore.add("§eClick to purchase"); meta.setLore(lore);
        meta.getPersistentDataContainer().set(new NamespacedKey(plugin,"shop_product"),PersistentDataType.STRING,product.id());
        stack.setItemMeta(meta);
        if(product.special().startsWith("spawner:")) {
            try { org.bukkit.inventory.meta.BlockStateMeta bm=(org.bukkit.inventory.meta.BlockStateMeta)stack.getItemMeta(); org.bukkit.block.CreatureSpawner cs=(org.bukkit.block.CreatureSpawner)bm.getBlockState(); cs.setSpawnedType(EntityType.valueOf(product.special().substring(8))); bm.setBlockState(cs); bm.getPersistentDataContainer().set(new NamespacedKey(plugin,"stacked_spawner_type"),PersistentDataType.STRING,product.special().substring(8)); stack.setItemMeta(bm); } catch(Exception ignored){}
        }
        if(product.enchants().length>0){ItemMeta im=stack.getItemMeta();for(int i=0;i<product.enchants().length;i++)im.addEnchant(product.enchants()[i],product.levels()[i],true);if(product.special().equals("shard3x3")||product.special().equals("treechop")){im.setUnbreakable(true);im.getPersistentDataContainer().set(new NamespacedKey(plugin,"munchy_special_tool"),PersistentDataType.STRING,product.id());im.getPersistentDataContainer().set(new NamespacedKey(plugin,"munchy_tool_damage"),PersistentDataType.INTEGER,0);}stack.setItemMeta(im);}
        return stack;
    }
    private void openCategory(Player p,String category){Inventory inv=Bukkit.createInventory(null,54,categoryTitle(category));int slot=0;if(category.equals("Blocks")){inv.setItem(22,item(Material.BARRIER,"&cComing Soon","&7The Blocks category is undecided for now."));}else{for(ShopProduct product:products(category)){if(slot>=45)break;inv.setItem(slot,productIcon(product));slot++;}}inv.setItem(49,item(Material.ARROW,"&cBack to Shop","&7Return to categories"));p.openInventory(inv);}
    @EventHandler public void onInventoryClick(InventoryClickEvent e) {
        if(!(e.getWhoClicked() instanceof Player p))return;String title=e.getView().getTitle();
        if(!title.equals(SHOP_TITLE)&&!title.startsWith(MunchySMP.color("&5Shop: &d")))return;
        e.setCancelled(true);if(e.getClickedInventory()==null||e.getClickedInventory()!=e.getView().getTopInventory())return;
        ItemStack clicked=e.getCurrentItem();if(clicked==null||!clicked.hasItemMeta())return;
        if(title.equals(SHOP_TITLE)){String n=ChatColor.stripColor(clicked.getItemMeta().getDisplayName());if(Set.of("PvP","Redstone","Blocks","End","Nether","Food","Shards").contains(n))openCategory(p,n);return;}
        if(clicked.getType()==Material.ARROW){openShop(p);return;}
        String id=clicked.getItemMeta().getPersistentDataContainer().get(new NamespacedKey(plugin,"shop_product"),PersistentDataType.STRING);if(id==null)return;
        String category=ChatColor.stripColor(title).replace("Shop: ","");ShopProduct product=products(category).stream().filter(x->x.id().equals(id)).findFirst().orElse(null);if(product==null)return;
        purchase(p,product);
    }
    private void purchase(Player p,ShopProduct product){
        if(product.shards()&&currentShards(p)<product.price()){p.sendMessage("§cNot enough shards. Price: "+product.price()+" shards.");return;}
        if(!product.shards()&&plugin.economy().balance(p)<product.price()){p.sendMessage("§cNot enough money. Price: "+plugin.money(product.price()));return;}
        ItemStack reward;
        if(product.id().endsWith("_key")){reward=null;}
        else reward=productIcon(product);
        if(reward!=null){ItemMeta rm=reward.getItemMeta();if(rm!=null)rm.getPersistentDataContainer().remove(new NamespacedKey(plugin,"shop_product"));if(rm!=null)reward.setItemMeta(rm);}
        if(product.special().startsWith("spawner:")){try{org.bukkit.inventory.meta.BlockStateMeta bm=(org.bukkit.inventory.meta.BlockStateMeta)reward.getItemMeta();org.bukkit.block.CreatureSpawner cs=(org.bukkit.block.CreatureSpawner)bm.getBlockState();cs.setSpawnedType(EntityType.valueOf(product.special().substring(8)));bm.setBlockState(cs);bm.getPersistentDataContainer().set(new NamespacedKey(plugin,"stacked_spawner_type"),PersistentDataType.STRING,product.special().substring(8));reward.setItemMeta(bm);}catch(Exception ex){p.sendMessage("§cCould not create that spawner.");return;}}
        if(reward!=null && p.getInventory().firstEmpty()==-1){p.sendMessage("§cYour inventory is full. Make room before purchasing.");return;}
        if(product.shards())setCurrentShards(p,currentShards(p)-product.price());else plugin.economy().withdraw(p,product.price());
        if(product.id().endsWith("_key")){String tier=product.id().replace("_key","");CrateManager.addKey(plugin,p.getUniqueId(),tier,1);p.sendMessage("§aPurchased 1 "+tier.substring(0,1).toUpperCase(Locale.ROOT)+tier.substring(1)+" Crate key. Use /crates to view your keys.");}
        else {p.getInventory().addItem(reward);p.sendMessage("§aPurchased "+product.display()+" for "+product.price()+(product.shards()?" shards":" dollars")+".");}
    }

    @EventHandler public void onMove(PlayerMoveEvent e){Player p=e.getPlayer();if(frozen.contains(p.getUniqueId())&&e.getTo()!=null&&(e.getFrom().getX()!=e.getTo().getX()||e.getFrom().getZ()!=e.getTo().getZ())){e.setTo(e.getFrom());return;}if(e.getTo()==null||p.isFlying()||p.isInsideVehicle()||p.getGameMode()!=GameMode.SURVIVAL)return;double dx=e.getTo().getX()-e.getFrom().getX(),dz=e.getTo().getZ()-e.getFrom().getZ();if(dx*dx+dz*dz>4.0&&p.getVelocity().getY()>=-0.1){flag(p,"Unusual horizontal movement (review only)");}}
    private void flag(Player p,String why){List<String> list=suspicious.computeIfAbsent(p.getUniqueId(),k->new ArrayList<>());if(list.size()>100)list.remove(0);list.add(System.currentTimeMillis()+": "+why);susData.set(p.getUniqueId().toString(),list);save(susData,susFile);for(Player staff:Bukkit.getOnlinePlayers())if(staff.isOp()||staff.hasPermission("munchysmp.admin"))staff.sendMessage("§c[SUS] §e"+p.getName()+" §7- "+why);}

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
        for (org.bukkit.entity.Entity entity : location.getWorld().getNearbyEntities(location, 2.5, 2.5, 2.5)) {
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
            int amount = Math.min(64, remaining);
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
            Location dropAt = origin.getLocation().add(0.5, 0.5, 0.5);
            for (ItemStack drop : origin.getDrops(tool)) {
                if (drop != null && !drop.getType().isAir() && drop.getAmount() > 0) dropDrillItems(dropAt, drop);
            }

            int damage = 1;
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
