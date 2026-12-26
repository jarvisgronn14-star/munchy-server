package dev.munchysmp.core;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.command.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.SpawnerSpawnEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.Statistic;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.NamespacedKey;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/** Persistent progression, player-market and stacked-spawner systems. */
public final class GameplaySystems implements CommandExecutor, Listener {
    private final MunchySMP plugin;
    private final File shardsFile, shopsFile, kitsFile, spawnerDataFile;
    private final YamlConfiguration shards, shops, kits, spawnerData;
    private final NamespacedKey spawnerType, spawnerCount, marketListingId, spawnerFilters;
    private static final String MARKET_TITLE = "§5§lMunchySMP Player Market";
    private final Map<UUID, Map<String, Long>> kitCooldowns = new HashMap<>();
    private final File cooldownFile;
    private final YamlConfiguration cooldowns;
    private final Map<UUID, Long> mutedUntil = new HashMap<>();

    public GameplaySystems(MunchySMP plugin) {
        this.plugin = plugin;
        shardsFile = file("shards.yml"); shopsFile = file("player-shops.yml"); kitsFile = file("kits.yml"); spawnerDataFile = file("spawner-storage.yml");
        cooldownFile = file("kit-cooldowns.yml");
        shards = YamlConfiguration.loadConfiguration(shardsFile);
        shops = YamlConfiguration.loadConfiguration(shopsFile);
        kits = YamlConfiguration.loadConfiguration(kitsFile);
        spawnerData = YamlConfiguration.loadConfiguration(spawnerDataFile);
        cooldowns = YamlConfiguration.loadConfiguration(cooldownFile);
        spawnerType = new NamespacedKey(plugin, "stacked_spawner_type");
        spawnerCount = new NamespacedKey(plugin, "stacked_spawner_count");
        marketListingId = new NamespacedKey(plugin, "market_listing_id");
        spawnerFilters = new NamespacedKey(plugin, "munchy_spawner_filters");
        for (String id : cooldowns.getKeys(false)) {
            try {
                UUID uuid = UUID.fromString(id);
                Map<String, Long> values = new HashMap<>();
                for (String kit : cooldowns.getConfigurationSection(id).getKeys(false)) values.put(kit, cooldowns.getLong(id + "." + kit));
                kitCooldowns.put(uuid, values);
            } catch (Exception ignored) { }
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, this::produceSpawnerDrops, 600L, 600L);
    }

    private File file(String name) { plugin.getDataFolder().mkdirs(); return new File(plugin.getDataFolder(), name); }
    private void save(YamlConfiguration data, File file) { try { data.save(file); } catch (IOException ex) { plugin.getLogger().severe("Could not save " + file.getName() + ": " + ex.getMessage()); } }
    private void msg(CommandSender s, String text) { s.sendMessage(plugin.message(text)); }
    private boolean admin(CommandSender s) { if (s.hasPermission("munchysmp.admin") || s.hasPermission("munchysmp.owner") || s.isOp()) return true; msg(s, "&cYou do not have permission."); return false; }
    private long shardBalance(UUID id) { YamlConfiguration latest = YamlConfiguration.loadConfiguration(shardsFile); return latest.getLong(id.toString(), 0); }
    private void setShards(UUID id, long amount) { YamlConfiguration latest = YamlConfiguration.loadConfiguration(shardsFile); latest.set(id.toString(), Math.max(0, amount)); save(latest, shardsFile); }
    private boolean takeShards(UUID id, long amount) { long b = shardBalance(id); if (amount <= 0 || b < amount) return false; setShards(id, b - amount); return true; }

    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);
        switch (cmd) {
            case "shards" -> {
                if (args.length == 0) { if (!(sender instanceof Player p)) return true; msg(sender, "&dYour shards: &f" + shardBalance(p.getUniqueId())); return true; }
                if (!admin(sender) || args.length != 3 || !args[0].equalsIgnoreCase("give")) { msg(sender, "&e/shards [give <player> <amount>]"); return true; }
                Player target = Bukkit.getPlayerExact(args[1]); long amount = parseLong(args[2]); if (target == null || amount <= 0) { msg(sender, "&cPlayer must be online and amount positive."); return true; }
                setShards(target.getUniqueId(), shardBalance(target.getUniqueId()) + amount); msg(sender, "&aGave " + amount + " shards to " + target.getName()); msg(target, "&aYou received " + amount + " shards."); return true;
            }
            case "kit" -> { return giveKit(sender, args); }
            case "leaderboard", "lb" -> { return leaderboard(sender, args); }
            case "playershop" -> { return playerShop(sender, args); }
            case "spawner" -> { return spawnerCommand(sender, args); }
            default -> { return false; }
        }
    }

    private long parseLong(String s) { try { return Long.parseLong(s); } catch (NumberFormatException e) { return -1; } }

    private boolean giveKit(CommandSender sender, String[] args) {
        if (!(sender instanceof Player p)) { msg(sender, "&cPlayers only."); return true; }
        String kit = args.length == 0 ? "starter" : args[0].toLowerCase(Locale.ROOT);
        if (!Set.of("starter", "pvp", "farmer").contains(kit)) { msg(sender, "&eAvailable kits: starter, pvp, farmer. Use /kit <name>"); return true; }
        long now = System.currentTimeMillis(); long ready = kitCooldowns.getOrDefault(p.getUniqueId(), Map.of()).getOrDefault(kit, 0L);
        if (ready > now) { msg(sender, "&cThat kit is on cooldown for " + ((ready - now + 59999) / 60000) + " minutes."); return true; }
        if (kit.equals("pvp") && !p.hasPermission("munchysmp.kit.pvp") && !p.hasPermission("munchysmp.admin")) { msg(sender, "&cYou need the PvP kit rank."); return true; }
        List<?> configured = kits.getList("kits." + kit + ".items");
        List<ItemStack> items = new ArrayList<>();
        if (configured != null) for (Object value : configured) if (value instanceof ItemStack stack) items.add(stack.clone());
        if (items.isEmpty()) {
            switch (kit) {
                case "starter" -> { items.add(new ItemStack(Material.STONE_SWORD)); items.add(new ItemStack(Material.IRON_PICKAXE)); items.add(new ItemStack(Material.COOKED_BEEF, 16)); items.add(new ItemStack(Material.TORCH, 32)); }
                case "pvp" -> { items.add(new ItemStack(Material.DIAMOND_SWORD)); items.add(new ItemStack(Material.IRON_CHESTPLATE)); items.add(new ItemStack(Material.GOLDEN_APPLE, 4)); items.add(new ItemStack(Material.COOKED_BEEF, 32)); }
                case "farmer" -> { items.add(new ItemStack(Material.IRON_HOE)); items.add(new ItemStack(Material.BAMBOO, 32)); items.add(new ItemStack(Material.KELP, 32)); items.add(new ItemStack(Material.WHEAT_SEEDS, 32)); }
            }
        }
        for (ItemStack stack : items) p.getInventory().addItem(stack).values().forEach(left -> p.getWorld().dropItemNaturally(p.getLocation(), left));
        long cooldown = kits.getLong("kits." + kit + ".cooldown-seconds", kit.equals("starter") ? 86400 : 43200);
        kitCooldowns.computeIfAbsent(p.getUniqueId(), k -> new HashMap<>()).put(kit, now + cooldown * 1000);
        cooldowns.set(p.getUniqueId() + "." + kit, now + cooldown * 1000); save(cooldowns, cooldownFile);
        msg(p, "&aYou claimed the " + kit + " kit."); return true;
    }

    private boolean leaderboard(CommandSender sender, String[] args) {
        String type = args.length == 0 ? "money" : args[0].toLowerCase(Locale.ROOT);
        if (!Set.of("money", "shards", "kills", "playtime").contains(type)) { msg(sender, "&e/leaderboard <money|shards|kills|playtime>"); return true; }
        List<OfflinePlayer> players = new ArrayList<>(Arrays.asList(Bukkit.getOfflinePlayers()));
        players.sort((a, b) -> Long.compare(metric(b, type), metric(a, type)));
        msg(sender, "&5&lMUNCHYSMP " + type.toUpperCase(Locale.ROOT) + " LEADERBOARD");
        int shown = 0; for (OfflinePlayer op : players) { long value = metric(op, type); if (value <= 0 && shown >= 3) continue; msg(sender, "&d#" + (++shown) + " &f" + (op.getName() == null ? op.getUniqueId().toString().substring(0, 8) : op.getName()) + " &7- &f" + (type.equals("money") ? plugin.money(value) : type.equals("playtime") ? (value / 1200) + " minutes" : value)); if (shown == 10) break; }
        if (shown == 0) msg(sender, "&7No leaderboard data yet."); return true;
    }
    private long metric(OfflinePlayer p, String type) { return switch (type) { case "money" -> (long) (plugin.economy().balance(p) * 100); case "shards" -> shardBalance(p.getUniqueId()); case "kills" -> p.getStatistic(Statistic.PLAYER_KILLS); default -> p.getStatistic(Statistic.PLAY_ONE_MINUTE); }; }

    private boolean playerShop(CommandSender sender, String[] args) {
        if (!(sender instanceof Player p)) { msg(sender, "&cPlayers only."); return true; }
        if (args.length == 0 || args[0].equalsIgnoreCase("list") || args[0].equalsIgnoreCase("gui")) {
            openPlayerMarket(p);
            return true;
        }
        if (args[0].equalsIgnoreCase("create")) {
            if (args.length != 2) { msg(p, "&e/playershop create <price> (hold the item stack)"); return true; }
            ItemStack hand = p.getInventory().getItemInMainHand(); double price; try { price = Double.parseDouble(args[1]); } catch (NumberFormatException ex) { price = -1; }
            if (hand.getType().isAir() || price <= 0) { msg(p, "&cHold an item and enter a positive price."); return true; }
            int id = shops.getKeys(false).stream().mapToInt(k -> { try { return Integer.parseInt(k); } catch (Exception ex) { return 0; } }).max().orElse(0) + 1;
            shops.set(id + ".owner", p.getName()); shops.set(id + ".uuid", p.getUniqueId().toString()); shops.set(id + ".price", price); shops.set(id + ".item", hand.clone()); p.getInventory().setItemInMainHand(null); save(shops, shopsFile); msg(p, "&aListed item as market listing #" + id + ". Use /playershop list."); return true;
        }
        if (args[0].equalsIgnoreCase("buy") && args.length == 2) { purchaseListing(p, args[1]); return true; }
        if (args[0].equalsIgnoreCase("remove") && args.length == 2) {
            String id = args[1]; if (!p.getUniqueId().toString().equals(shops.getString(id + ".uuid")) && !admin(p)) return true;
            ItemStack stack = shops.getItemStack(id + ".item"); if (stack == null) { msg(p, "&cListing not found."); return true; }
            p.getInventory().addItem(stack); shops.set(id, null); save(shops, shopsFile); msg(p, "&aListing removed and item returned."); return true;
        }
        msg(p, "&e/playershop [gui|list|create <price>|buy <id>|remove <id>]"); return true;
    }

    private void openPlayerMarket(Player player) {
        Inventory inv = Bukkit.createInventory(null, 54, MARKET_TITLE);
        int slot = 0;
        for (String id : shops.getKeys(false)) {
            ItemStack listed = shops.getItemStack(id + ".item");
            if (listed == null || listed.getType().isAir()) continue;
            if (slot >= 45) break;
            ItemStack display = listed.clone();
            var meta = display.getItemMeta();
            List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
            lore.add("§8----------------");
            lore.add("§7Seller: §d" + shops.getString(id + ".owner", "Unknown"));
            lore.add("§7Price: §a" + plugin.money(shops.getDouble(id + ".price")));
            lore.add("§eClick to purchase");
            meta.setLore(lore);
            meta.getPersistentDataContainer().set(marketListingId, PersistentDataType.INTEGER, Integer.parseInt(id));
            display.setItemMeta(meta);
            inv.setItem(slot++, display);
        }
        ItemStack info = new ItemStack(Material.NETHER_STAR);
        var infoMeta = info.getItemMeta();
        infoMeta.setDisplayName("§d§lYour Player Market");
        infoMeta.setLore(List.of("§7Create a listing with:", "§f/playershop create <price>", "§7Hold the item you want to sell.", "§8Listings are saved between restarts."));
        info.setItemMeta(infoMeta);
        inv.setItem(49, info);
        player.openInventory(inv);
        if (slot == 0) msg(player, "&7There are no player listings yet.");
    }

    @EventHandler public void onMarketClick(org.bukkit.event.inventory.InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || !MARKET_TITLE.equals(event.getView().getTitle())) return;
        event.setCancelled(true);
        if (event.getRawSlot() < 0 || event.getRawSlot() >= event.getView().getTopInventory().getSize()) return;
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || !clicked.hasItemMeta()) return;
        Integer id = clicked.getItemMeta().getPersistentDataContainer().get(marketListingId, PersistentDataType.INTEGER);
        if (id == null) return;
        purchaseListing(player, String.valueOf(id));
        openPlayerMarket(player);
    }

    private void purchaseListing(Player player, String id) {
        ItemStack stack = shops.getItemStack(id + ".item");
        if (stack == null) { msg(player, "&cThat listing is no longer available."); return; }
        if (player.getUniqueId().toString().equals(shops.getString(id + ".uuid"))) { msg(player, "&cYou cannot buy your own listing."); return; }
        double price = shops.getDouble(id + ".price");
        if (!plugin.economy().withdraw(player, price)) { msg(player, "&cNot enough money. Price: " + plugin.money(price)); return; }
        String ownerId = shops.getString(id + ".uuid");
        try { plugin.economy().deposit(Bukkit.getOfflinePlayer(UUID.fromString(ownerId)), price); }
        catch (Exception ex) { plugin.economy().deposit(Bukkit.getOfflinePlayer(shops.getString(id + ".owner")), price); }
        Map<Integer, ItemStack> overflow = player.getInventory().addItem(stack);
        overflow.values().forEach(left -> player.getWorld().dropItemNaturally(player.getLocation(), left));
        shops.set(id, null); save(shops, shopsFile);
        msg(player, "&aPurchased listing #" + id + " for " + plugin.money(price) + ".");
    }

    private boolean spawnerCommand(CommandSender sender, String[] args) {
        if (!admin(sender)) return true;
        if (args.length != 4 || !args[0].equalsIgnoreCase("give")) { msg(sender, "&e/spawner give <player> <mob> <amount>"); return true; }
        Player target = Bukkit.getPlayerExact(args[1]); EntityType type; int amount;
        try { type = EntityType.valueOf(args[2].toUpperCase(Locale.ROOT)); amount = Integer.parseInt(args[3]); } catch (Exception ex) { msg(sender, "&cInvalid mob type or amount."); return true; }
        if (target == null || !type.isAlive() || amount < 1 || amount > 64) { msg(sender, "&cPlayer must be online; amount 1-64 and mob must be a living entity."); return true; }
        ItemStack item = new ItemStack(Material.SPAWNER, amount); var meta = item.getItemMeta(); meta.setDisplayName("§5" + type.name() + " Spawner"); meta.getPersistentDataContainer().set(spawnerType, PersistentDataType.STRING, type.name()); item.setItemMeta(meta); target.getInventory().addItem(item); msg(sender, "&aGave " + amount + " " + type.name() + " spawner(s)."); return true;
    }

    private static final class SpawnerMenuHolder implements InventoryHolder {
        private final Location location; private final boolean filter; private Inventory inventory;
        private SpawnerMenuHolder(Location location, boolean filter) { this.location = location.clone(); this.filter = filter; }
        @Override public Inventory getInventory() { return inventory; }
    }

    private String spawnerPath(Location l) {
        return "spawners." + l.getWorld().getName() + "." + l.getBlockX() + "." + l.getBlockY() + "." + l.getBlockZ();
    }

    @EventHandler public void onSpawnerPlace(BlockPlaceEvent event) {
        ItemStack item = event.getItemInHand(); if (event.getBlockPlaced().getType() != Material.SPAWNER || !item.hasItemMeta()) return;
        String mob = item.getItemMeta().getPersistentDataContainer().get(spawnerType, PersistentDataType.STRING); if (mob == null) return;
        Block block = event.getBlockPlaced(); if (!(block.getState() instanceof CreatureSpawner spawner)) return;
        try {
            spawner.setSpawnedType(EntityType.valueOf(mob));
            spawner.getPersistentDataContainer().set(spawnerType, PersistentDataType.STRING, mob);
            spawner.getPersistentDataContainer().set(spawnerCount, PersistentDataType.INTEGER, 1);
            spawner.update(true, false);
            String path = spawnerPath(block.getLocation());
            if (!spawnerData.contains(path + ".contents")) spawnerData.set(path + ".contents", new ArrayList<>());
            if (!spawnerData.contains(path + ".filters")) spawnerData.set(path + ".filters", new ArrayList<>());
            save(spawnerData, spawnerDataFile);
        } catch (Exception ex) { plugin.getLogger().warning("Could not initialise custom spawner: " + ex.getMessage()); }
    }

    @EventHandler public void onSpawnerInteract(PlayerInteractEvent event) {
        if (event.getHand() != org.bukkit.inventory.EquipmentSlot.HAND || event.getClickedBlock() == null || event.getClickedBlock().getType() != Material.SPAWNER) return;
        if (!(event.getClickedBlock().getState() instanceof CreatureSpawner spawner)) return;
        String mob = spawner.getPersistentDataContainer().get(spawnerType, PersistentDataType.STRING);
        if (mob == null) return;
        ItemStack held = event.getItem();
        if (held != null && held.hasItemMeta()) {
            String heldMob = held.getItemMeta().getPersistentDataContainer().get(spawnerType, PersistentDataType.STRING);
            if (heldMob != null) {
                if (!mob.equals(heldMob)) { event.getPlayer().sendMessage("§cSpawner types must match."); return; }
                int count = spawner.getPersistentDataContainer().getOrDefault(spawnerCount, PersistentDataType.INTEGER, 1);
                if (count >= 10) { event.getPlayer().sendMessage("§cThis spawner is already at the 10x stack limit."); return; }
                event.setCancelled(true); int add = Math.min(held.getAmount(), 10 - count); count += add;
                spawner.getPersistentDataContainer().set(spawnerCount, PersistentDataType.INTEGER, count); spawner.update(true, false);
                if (held.getAmount() == add) event.getPlayer().getInventory().setItem(event.getHand(), null); else held.setAmount(held.getAmount() - add);
                event.getPlayer().sendMessage("§aSpawner upgraded to §e" + count + "x§a."); return;
            }
        }
        event.setCancelled(true);
        openSpawnerMenu(event.getPlayer(), event.getClickedBlock().getLocation());
    }

    private void openSpawnerMenu(Player player, Location location) {
        String path = spawnerPath(location);
        if (!(location.getBlock().getState() instanceof CreatureSpawner spawner)) return;
        String mob = spawner.getSpawnedType().name();
        SpawnerMenuHolder holder = new SpawnerMenuHolder(location, false);
        Inventory inv = Bukkit.createInventory(holder, 54, "§5§l" + prettyMob(mob) + " Spawner"); holder.inventory = inv;
        ConfigurationSection contents = spawnerData.getConfigurationSection(path + ".contents");
        if (contents != null) for (String key : contents.getKeys(false)) {
            try { int slot = Integer.parseInt(key); ItemStack stack = contents.getItemStack(key); if (slot >= 0 && slot < 45 && stack != null) inv.setItem(slot, stack); } catch (NumberFormatException ignored) { }
        }
        inv.setItem(49, menuItem(Material.HOPPER, "§d§lItem Filters", "§7Choose which mob drops to collect."));
        inv.setItem(53, menuItem(Material.BARRIER, "§cClose", "§7Close this spawner."));
        player.openInventory(inv);
    }

    private void openSpawnerFilters(Player player, Location location) {
        if (!(location.getBlock().getState() instanceof CreatureSpawner spawner)) return;
        String mob = spawner.getSpawnedType().name(); String path = spawnerPath(location);
        SpawnerMenuHolder holder = new SpawnerMenuHolder(location, true);
        Inventory inv = Bukkit.createInventory(holder, 27, "§5§lSpawner Item Filters"); holder.inventory = inv;
        Set<Material> filtered = new HashSet<>(); for (String name : spawnerData.getStringList(path + ".filters")) try { filtered.add(Material.valueOf(name)); } catch (Exception ignored) { }
        List<ItemStack> drops = possibleSpawnerDrops(mob); int slot = 0;
        for (ItemStack drop : drops) {
            if (slot >= 18) break;
            ItemStack icon = drop.clone(); var meta = icon.getItemMeta(); boolean blocked = filtered.contains(icon.getType());
            meta.setDisplayName((blocked ? "§c[NOT COLLECTED] " : "§a[COLLECTING] ") + prettyMob(icon.getType().name()));
            meta.setLore(List.of(blocked ? "§7Click to start collecting this item." : "§7Click to stop collecting this item.")); icon.setItemMeta(meta); inv.setItem(slot++, icon);
        }
        inv.setItem(22, menuItem(Material.ARROW, "§eBack to Storage", "§7Return to stored drops."));
        player.openInventory(inv);
    }

    private ItemStack menuItem(Material material, String name, String lore) { ItemStack item = new ItemStack(material); var meta = item.getItemMeta(); meta.setDisplayName(name); meta.setLore(List.of(lore)); item.setItemMeta(meta); return item; }
    private String prettyMob(String raw) { String[] parts = raw.toLowerCase(Locale.ROOT).split("_"); StringJoiner out = new StringJoiner(" "); for (String part : parts) out.add(Character.toUpperCase(part.charAt(0)) + part.substring(1)); return out.toString(); }

    @EventHandler public void onCustomSpawnerBreak(BlockBreakEvent event) {
        Block block = event.getBlock(); if (block.getType() != Material.SPAWNER || !(block.getState() instanceof CreatureSpawner spawner)) return;
        String mob = spawner.getPersistentDataContainer().get(spawnerType, PersistentDataType.STRING); if (mob == null) return;
        event.setDropItems(false);
        ItemStack spawnerItem = new ItemStack(Material.SPAWNER); var meta = spawnerItem.getItemMeta();
        meta.setDisplayName("§5" + prettyMob(mob) + " Spawner"); meta.getPersistentDataContainer().set(spawnerType, PersistentDataType.STRING, mob); spawnerItem.setItemMeta(meta);
        block.getWorld().dropItemNaturally(block.getLocation(), spawnerItem);
        String path = spawnerPath(block.getLocation()); ConfigurationSection contents = spawnerData.getConfigurationSection(path + ".contents");
        if (contents != null) for (String key : contents.getKeys(false)) { ItemStack item = contents.getItemStack(key); if (item != null) block.getWorld().dropItemNaturally(block.getLocation(), item); }
        spawnerData.set(path, null); save(spawnerData, spawnerDataFile);
    }

    @EventHandler public void onSpawnerMenuClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof SpawnerMenuHolder holder)) return;
        event.setCancelled(true); if (!(event.getWhoClicked() instanceof Player player) || event.getClickedInventory() != event.getView().getTopInventory()) return;
        String path = spawnerPath(holder.location);
        if (holder.filter) {
            if (event.getSlot() == 22) { openSpawnerMenu(player, holder.location); return; }
            ItemStack clicked = event.getCurrentItem(); if (clicked == null || clicked.getType().isAir()) return;
            List<String> filters = new ArrayList<>(spawnerData.getStringList(path + ".filters"));
            if (filters.contains(clicked.getType().name())) filters.remove(clicked.getType().name()); else filters.add(clicked.getType().name());
            spawnerData.set(path + ".filters", filters); save(spawnerData, spawnerDataFile); openSpawnerFilters(player, holder.location); return;
        }
        if (event.getSlot() == 49) { openSpawnerFilters(player, holder.location); return; }
        if (event.getSlot() == 53) { player.closeInventory(); return; }
        int slot = event.getSlot(); if (slot < 0 || slot >= 45) return;
        ItemStack stored = event.getCurrentItem(); if (stored == null || stored.getType().isAir()) return;
        Inventory preview = Bukkit.createInventory(null, 36);
        preview.setContents(player.getInventory().getStorageContents());
        Map<Integer, ItemStack> overflow = preview.addItem(stored.clone());
        if (!overflow.isEmpty()) { player.sendMessage("§cMake room in your inventory first."); return; }
        player.getInventory().setStorageContents(preview.getContents());
        event.getView().getTopInventory().setItem(slot, null); saveSpawnerInventory(holder.location, event.getView().getTopInventory());
    }

    @EventHandler public void onSpawnerMenuClose(InventoryCloseEvent event) {
        if (event.getInventory().getHolder() instanceof SpawnerMenuHolder holder && !holder.filter) saveSpawnerInventory(holder.location, event.getInventory());
    }

    private void saveSpawnerInventory(Location location, Inventory inventory) {
        String path = spawnerPath(location) + ".contents"; spawnerData.set(path, null);
        for (int i = 0; i < 45; i++) { ItemStack item = inventory.getItem(i); if (item != null && !item.getType().isAir()) spawnerData.set(path + "." + i, item); }
        save(spawnerData, spawnerDataFile);
    }

    private List<ItemStack> possibleSpawnerDrops(String mob) {
        return switch (mob) {
            case "SKELETON", "STRAY", "WITHER_SKELETON" -> List.of(new ItemStack(Material.BONE), new ItemStack(Material.ARROW));
            case "COW" -> List.of(new ItemStack(Material.LEATHER), new ItemStack(Material.BEEF));
            case "PIG" -> List.of(new ItemStack(Material.PORKCHOP));
            case "SPIDER", "CAVE_SPIDER" -> List.of(new ItemStack(Material.STRING), new ItemStack(Material.SPIDER_EYE));
            case "CREEPER" -> List.of(new ItemStack(Material.GUNPOWDER));
            case "BLAZE" -> List.of(new ItemStack(Material.BLAZE_ROD));
            case "IRON_GOLEM" -> List.of(new ItemStack(Material.IRON_INGOT), new ItemStack(Material.POPPY));
            case "ZOMBIFIED_PIGLIN", "ZOMBIE_PIGMAN" -> List.of(new ItemStack(Material.ROTTEN_FLESH), new ItemStack(Material.GOLD_NUGGET));
            case "ZOMBIE", "HUSK", "DROWNED" -> List.of(new ItemStack(Material.ROTTEN_FLESH));
            case "ENDERMAN" -> List.of(new ItemStack(Material.ENDER_PEARL));
            case "GHAST" -> List.of(new ItemStack(Material.GHAST_TEAR));
            case "WITCH" -> List.of(new ItemStack(Material.REDSTONE), new ItemStack(Material.GLOWSTONE_DUST), new ItemStack(Material.SUGAR), new ItemStack(Material.STICK));
            default -> List.of(new ItemStack(Material.BONE));
        };
    }

    private void produceSpawnerDrops() {
        for (World world : Bukkit.getWorlds()) for (org.bukkit.block.BlockState state : world.getLoadedChunks().length == 0 ? new org.bukkit.block.BlockState[0] : Arrays.stream(world.getLoadedChunks()).flatMap(chunk -> Arrays.stream(chunk.getTileEntities())).toArray(org.bukkit.block.BlockState[]::new)) {
            if (!(state instanceof CreatureSpawner spawner)) continue;
            String mob = spawner.getPersistentDataContainer().get(spawnerType, PersistentDataType.STRING); if (mob == null) continue;
            String path = spawnerPath(spawner.getLocation()); Set<String> filters = new HashSet<>(spawnerData.getStringList(path + ".filters"));
            List<ItemStack> possible = possibleSpawnerDrops(mob).stream().filter(item -> !filters.contains(item.getType().name())).toList();
            if (possible.isEmpty()) continue;
            List<ItemStack> stored = new ArrayList<>(); ConfigurationSection section = spawnerData.getConfigurationSection(path + ".contents");
            if (section != null) for (String key : section.getKeys(false)) { ItemStack item = section.getItemStack(key); if (item != null) stored.add(item.clone()); }
            int amount = 1 + ThreadLocalRandom.current().nextInt(3);
            for (int i = 0; i < amount; i++) {
                ItemStack drop = possible.get(ThreadLocalRandom.current().nextInt(possible.size())).clone();
                boolean merged = false; for (ItemStack current : stored) if (current.isSimilar(drop) && current.getAmount() < current.getMaxStackSize()) { current.setAmount(current.getAmount() + 1); merged = true; break; }
                if (!merged && stored.size() < 45) stored.add(drop);
            }
            spawnerData.set(path + ".contents", null); for (int i = 0; i < stored.size(); i++) spawnerData.set(path + ".contents." + i, stored.get(i));
        }
        save(spawnerData, spawnerDataFile);
    }

    @EventHandler public void onStackedSpawnerSpawn(SpawnerSpawnEvent event) {
        CreatureSpawner spawner = event.getSpawner(); if (spawner == null) return;
        if (spawner.getPersistentDataContainer().has(spawnerType, PersistentDataType.STRING)) { event.setCancelled(true); return; }
        int stack = spawner.getPersistentDataContainer().getOrDefault(spawnerCount, PersistentDataType.INTEGER, 1);
        if (stack <= 1) return;
        EntityType type = spawner.getSpawnedType(); Location base = event.getLocation();
        for (int i = 1; i < Math.min(stack, 10); i++) { double angle = (Math.PI * 2 * i) / Math.min(stack, 10); Location at = base.clone().add(Math.cos(angle) * 1.2, 0, Math.sin(angle) * 1.2); event.getLocation().getWorld().spawnEntity(at, type); }
    }

    @EventHandler public void onShardMine(BlockBreakEvent event) {
        if (event.isCancelled() || event.getPlayer().getGameMode() != GameMode.SURVIVAL) return;
        if (ThreadLocalRandom.current().nextDouble() < plugin.getConfig().getDouble("shards.drop-chance", 0.025)) {
            long amount = 1 + ThreadLocalRandom.current().nextInt(Math.max(1, plugin.getConfig().getInt("shards.max-drop", 2)));
            setShards(event.getPlayer().getUniqueId(), shardBalance(event.getPlayer().getUniqueId()) + amount);
            event.getPlayer().sendMessage("§5+" + amount + " Shards"); event.getPlayer().spawnParticle(Particle.PORTAL, event.getBlock().getLocation().add(.5,.5,.5), 8, .25,.25,.25,.05);
        }
    }

    @EventHandler public void onChat(AsyncPlayerChatEvent event) {
        Long until = mutedUntil.get(event.getPlayer().getUniqueId()); if (until == null) return;
        if (until <= System.currentTimeMillis()) { mutedUntil.remove(event.getPlayer().getUniqueId()); return; }
        event.setCancelled(true); event.getPlayer().sendMessage("§cYou are muted for another " + ((until - System.currentTimeMillis() + 59999) / 60000) + " minute(s).");
    }
}
