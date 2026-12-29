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
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.NamespacedKey;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.TextComponent;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/** Persistent progression, player-market and stacked-spawner systems. */
public final class GameplaySystems implements CommandExecutor, Listener {
    private final MunchySMP plugin;
    private final File shardsFile, shopsFile, kitsFile;
    private final YamlConfiguration shards, shops, kits;
    private final NamespacedKey spawnerType, spawnerCount, marketListingId;
    private static final String MARKET_TITLE = "§5§lMunchySMP Player Market";
    private static final String KIT_EDITOR_PREFIX = "§5§lKit Editor: ";
    private static final String KIT_MENU_TITLE = "§5§lMunchySMP Kits";
    private final Map<UUID, Map<String, Long>> kitCooldowns = new HashMap<>();
    private final File cooldownFile;
    private final YamlConfiguration cooldowns;
    private final Map<UUID, Long> mutedUntil = new HashMap<>();

    public GameplaySystems(MunchySMP plugin) {
        this.plugin = plugin;
        shardsFile = file("shards.yml"); shopsFile = file("player-shops.yml"); kitsFile = file("kits.yml");
        cooldownFile = file("kit-cooldowns.yml");
        shards = YamlConfiguration.loadConfiguration(shardsFile);
        shops = YamlConfiguration.loadConfiguration(shopsFile);
        kits = YamlConfiguration.loadConfiguration(kitsFile);
        cooldowns = YamlConfiguration.loadConfiguration(cooldownFile);
        spawnerType = new NamespacedKey(plugin, "stacked_spawner_type");
        spawnerCount = new NamespacedKey(plugin, "stacked_spawner_count");
        marketListingId = new NamespacedKey(plugin, "market_listing_id");
        for (String id : cooldowns.getKeys(false)) {
            try {
                UUID uuid = UUID.fromString(id);
                Map<String, Long> values = new HashMap<>();
                for (String kit : cooldowns.getConfigurationSection(id).getKeys(false)) values.put(kit, cooldowns.getLong(id + "." + kit));
                kitCooldowns.put(uuid, values);
            } catch (Exception ignored) { }
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);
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
                if (args.length == 0) {
                    if (!(sender instanceof Player p)) return true;
                    msg(sender, "&dYour shards: &d" + MunchySMP.compactNumber(shardBalance(p.getUniqueId())));
                    return true;
                }
                boolean privileged = sender.hasPermission("munchysmp.owner") || sender.hasPermission("munchysmp.dev");
                if (!privileged || !(sender instanceof Player p)) {
                    msg(sender, "&cOnly Owner and Dev can manage shards.");
                    return true;
                }
                String action = args[0].toLowerCase(Locale.ROOT);
                if (action.equals("give")) {
                    if (args.length != 2) { msg(p, "&e/shards give <amount>"); return true; }
                    long amount = parseLong(args[1]);
                    if (amount <= 0) { msg(p, "&cEnter a positive shard amount."); return true; }
                    long balance = shardBalance(p.getUniqueId());
                    if (Long.MAX_VALUE - balance < amount) { msg(p, "&cThat amount is too large."); return true; }
                    setShards(p.getUniqueId(), balance + amount);
                    msg(p, "&aAdded &d" + MunchySMP.compactNumber(amount) + " shards to your balance. New balance: &d" + MunchySMP.compactNumber(shardBalance(p.getUniqueId())));
                    return true;
                }
                if (action.equals("take")) {
                    Player target;
                    long amount;
                    if (args.length == 2) {
                        target = p;
                        amount = parseLong(args[1]);
                    } else if (args.length == 3) {
                        target = Bukkit.getPlayerExact(args[1]);
                        if (target == null) { msg(p, "&cThat player must be online to have shards removed."); return true; }
                        amount = parseLong(args[2]);
                    } else {
                        msg(p, "&e/shards take <amount> OR /shards take <player> <amount>");
                        return true;
                    }
                    if (amount <= 0) { msg(p, "&cEnter a positive shard amount."); return true; }
                    long balance = shardBalance(target.getUniqueId());
                    if (balance < amount) {
                        msg(p, "&c" + target.getName() + " only has " + MunchySMP.compactNumber(balance) + " shards.");
                        return true;
                    }
                    setShards(target.getUniqueId(), balance - amount);
                    long remaining = shardBalance(target.getUniqueId());
                    msg(p, "&aRemoved &d" + MunchySMP.compactNumber(amount) + " shards from " + target.getName() + ". Their new balance: &d" + MunchySMP.compactNumber(remaining));
                    if (target != p) msg(target, "&c" + MunchySMP.compactNumber(amount) + " shards have been removed from your balance by staff.");
                    return true;
                }
                msg(p, "&e/shards | /shards give <amount> | /shards take <amount> | /shards take <player> <amount>");
                return true;
            }
            case "eco" -> {
                if (!sender.hasPermission("munchysmp.owner") || !(sender instanceof Player owner)) {
                    msg(sender, "&cOnly the server owner can use economy management commands.");
                    return true;
                }
                if (args.length < 2 || args.length > 3) {
                    msg(owner, "&e/eco give <amount> | /eco give <player> <amount>");
                    msg(owner, "&e/eco take <amount> | /eco take <player> <amount>");
                    return true;
                }
                String action = args[0].toLowerCase(Locale.ROOT);
                if (!action.equals("give") && !action.equals("take")) {
                    msg(owner, "&cUse give or take.");
                    return true;
                }
                OfflinePlayer target = owner;
                String amountText;
                if (args.length == 2) {
                    amountText = args[1];
                } else {
                    target = Bukkit.getOfflinePlayer(args[1]);
                    if (!target.isOnline() && !target.hasPlayedBefore()) {
                        msg(owner, "&cThat player has never joined the server.");
                        return true;
                    }
                    amountText = args[2];
                }
                double amount;
                amount = MoneyAmount.parse(amountText);
                if (!Double.isFinite(amount) || amount <= 0) {
                    msg(owner, "&cEnter a valid positive amount.");
                    return true;
                }
                if (action.equals("give")) {
                    plugin.economy().deposit(target, amount);
                } else if (!plugin.economy().withdraw(target, amount)) {
                    msg(owner, "&cThat player does not have enough money to remove.");
                    return true;
                }
                msg(owner, "&a" + (action.equals("give") ? "Added " : "Removed ")
                        + plugin.money(amount) + (target.getUniqueId().equals(owner.getUniqueId()) ? " " + (action.equals("give") ? "to" : "from") + " your balance." : " " + (action.equals("give") ? "to " : "from ") + target.getName() + ".")
                        + " New balance: &f" + plugin.money(plugin.economy().balance(target)));
                if (target.isOnline() && !target.getUniqueId().equals(owner.getUniqueId())) {
                    target.getPlayer().sendMessage(plugin.message("&eThe owner " + (action.equals("give") ? "added " : "removed ")
                            + plugin.money(amount) + (action.equals("give") ? " to" : " from") + " your balance."));
                }
                return true;
            }
            case "kit" -> { return giveKit(sender, args); }
            case "discord" -> { return discordCommand(sender, args); }
            case "store" -> { return storeCommand(sender, args); }
            case "leaderboard", "lb" -> { return leaderboard(sender, args); }
            case "playershop" -> { return playerShop(sender, args); }
            case "spawner" -> { return spawnerCommand(sender, args); }
            default -> { return false; }
        }
    }


    private boolean discordCommand(CommandSender sender, String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("set")) {
            if (!sender.hasPermission("munchysmp.owner") && !sender.isOp()) {
                msg(sender, "&cOnly the owner can change the Discord invite.");
                return true;
            }
            if (args.length != 2) {
                msg(sender, "&e/discord set <invite-link>");
                return true;
            }
            String invite = args[1].trim();
            if (!invite.startsWith("https://")) invite = "https://" + invite;
            try {
                URI uri = URI.create(invite);
                String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
                boolean validHost = host.equals("discord.gg")
                        || (host.equals("discord.com") && uri.getPath() != null && uri.getPath().startsWith("/invite/"));
                if (!"https".equalsIgnoreCase(uri.getScheme()) || !validHost || uri.getUserInfo() != null) {
                    msg(sender, "&cUse a valid discord.gg invite or discord.com/invite link.");
                    return true;
                }
            } catch (IllegalArgumentException ex) {
                msg(sender, "&cThat Discord invite link is invalid.");
                return true;
            }
            plugin.getConfig().set("discord.invite", invite);
            plugin.saveConfig();
            msg(sender, "&aDiscord invite saved. Players can now use /discord.");
            return true;
        }
        if (args.length != 0) {
            msg(sender, "&e/discord or /discord set <invite-link>");
            return true;
        }
        String invite = plugin.getConfig().getString("discord.invite", "").trim();
        if (invite.isEmpty()) {
            msg(sender, "&cThe Discord invite has not been configured yet. Ask the owner to use /discord set <invite-link>.");
            return true;
        }
        if (sender instanceof Player player) {
            TextComponent label = new TextComponent("§d§lJoin the MunchySMP Discord: ");
            TextComponent link = new TextComponent("§b§n" + invite);
            link.setClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, invite));
            player.spigot().sendMessage(label, link);
        } else {
            sender.sendMessage("MunchySMP Discord: " + invite);
        }
        return true;
    }

    private boolean storeCommand(CommandSender sender, String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("set")) {
            if (!sender.hasPermission("munchysmp.owner") && !sender.isOp()) {
                msg(sender, "&cOnly the owner can change the store link.");
                return true;
            }
            if (args.length != 2) {
                msg(sender, "&e/store set <tebex-store-link>");
                return true;
            }
            String url = args[1].trim();
            if (!url.startsWith("https://")) url = "https://" + url;
            try {
                URI uri = URI.create(url);
                if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null) {
                    msg(sender, "&cEnter a valid HTTPS store link.");
                    return true;
                }
            } catch (IllegalArgumentException ex) {
                msg(sender, "&cThat store link is invalid.");
                return true;
            }
            plugin.getConfig().set("store.url", url);
            plugin.saveConfig();
            msg(sender, "&aStore link saved. Players can now use /store.");
            return true;
        }
        if (args.length != 0) {
            msg(sender, "&e/store or /store set <tebex-store-link>");
            return true;
        }
        String url = plugin.getConfig().getString("store.url", "").trim();
        if (url.isEmpty()) {
            msg(sender, "&cThe store link has not been configured yet. Ask the owner to use /store set <tebex-store-link>.");
            return true;
        }
        if (sender instanceof Player player) {
            TextComponent label = new TextComponent("§d§lVisit the MunchySMP Store: ");
            TextComponent link = new TextComponent("§b§n" + url);
            link.setClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, url));
            player.spigot().sendMessage(label, link);
        } else {
            sender.sendMessage("MunchySMP Store: " + url);
        }
        return true;
    }

    private long parseLong(String s) { try { return Long.parseLong(s); } catch (NumberFormatException e) { return -1; } }

    private static final List<String> RANK_KITS = List.of("member", "vip", "elite", "prime", "pig", "pig+", "media", "media+");

    private void openKitMenu(Player player) {
        Inventory menu = Bukkit.createInventory(null, 27, KIT_MENU_TITLE);
        Material[] icons = {Material.GRAY_DYE, Material.GOLD_INGOT, Material.ORANGE_DYE, Material.LAPIS_LAZULI,
                Material.PURPLE_DYE, Material.WHITE_DYE, Material.EMERALD, Material.RED_DYE};
        String[] names = {"Member", "VIP", "Elite", "Prime", "Pig", "Pig+", "Media", "Media+"};
        String[] ranks = {"member", "vip", "elite", "prime", "pig", "pig+", "media", "media+"};
        int[] slots = {9, 10, 11, 12, 13, 14, 15, 16};
        boolean unlimited = player.hasPermission("munchysmp.owner") || player.hasPermission("munchysmp.dev") || player.isOp();
        for (int i = 0; i < ranks.length; i++) {
            String rank = ranks[i];
            ItemStack icon = new ItemStack(icons[i]);
            ItemMeta meta = icon.getItemMeta();
            meta.setDisplayName(MunchySMP.color("&f&l" + names[i] + " Kit"));
            List<String> lore = new ArrayList<>();
            lore.add(MunchySMP.color("&7Click to claim this kit."));
            if (unlimited) lore.add(MunchySMP.color("&aNo cooldown for Owner/Dev."));
            else {
                long ready = kitCooldowns.getOrDefault(player.getUniqueId(), Map.of()).getOrDefault(rank, 0L);
                lore.add(ready > System.currentTimeMillis()
                        ? MunchySMP.color("&cCooldown: " + ((ready - System.currentTimeMillis() + 59999) / 60000) + " minutes")
                        : MunchySMP.color("&aReady to claim!"));
                lore.add(MunchySMP.color("&7Cooldown: 24 hours"));
            }
            meta.setLore(lore);
            icon.setItemMeta(meta);
            menu.setItem(slots[i], icon);
        }
        ItemStack info = new ItemStack(Material.BOOK);
        ItemMeta infoMeta = info.getItemMeta();
        infoMeta.setDisplayName(MunchySMP.color("&d&lKit Information"));
        infoMeta.setLore(Arrays.asList(MunchySMP.color("&7Choose a rank kit above."), MunchySMP.color("&7Each kit has a 24-hour cooldown.")));
        info.setItemMeta(infoMeta);
        menu.setItem(22, info);
        player.openInventory(menu);
    }

    @EventHandler public void onKitMenuClick(org.bukkit.event.inventory.InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || !KIT_MENU_TITLE.equals(event.getView().getTitle())) return;
        event.setCancelled(true);
        int slot = event.getRawSlot();
        String[] ranks = {"member", "vip", "elite", "prime", "pig", "pig+", "media", "media+"};
        int[] slots = {9, 10, 11, 12, 13, 14, 15, 16};
        for (int i = 0; i < slots.length; i++) {
            if (slot == slots[i]) {
                player.closeInventory();
                giveKit(player, new String[]{ranks[i]});
                return;
            }
        }
    }

    private void giveKitItem(Player player, ItemStack item) {
        if (item == null || item.getType().isAir()) return;
        Map<Integer, ItemStack> overflow = player.getInventory().addItem(item.clone());
        for (ItemStack left : overflow.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), left);
        }
    }

    private boolean giveKit(CommandSender sender, String[] args) {
        if (!(sender instanceof Player p)) { msg(sender, "&cPlayers only."); return true; }
        if (args.length == 2 && args[0].equalsIgnoreCase("edit")) {
            if (!sender.hasPermission("munchysmp.owner") && !sender.isOp()) { msg(sender, "&cOnly the owner can edit kits."); return true; }
            String editKit = args[1].toLowerCase(Locale.ROOT);
            if (!RANK_KITS.contains(editKit)) { msg(sender, "&e/kit edit <member|vip|elite|prime|pig|pig+|media|media+>"); return true; }
            Inventory editor = Bukkit.createInventory(null, 54, KIT_EDITOR_PREFIX + editKit);
            List<?> saved = kits.getList("kits." + editKit + ".items");
            if (saved != null) for (int i = 0; i < Math.min(saved.size(), 54); i++)
                if (i < 45 || i > 49) if (saved.get(i) instanceof ItemStack stack) editor.setItem(i, stack.clone());
            List<?> armor = kits.getList("kits." + editKit + ".armor");
            if (armor != null) for (int i = 0; i < Math.min(armor.size(), 4); i++)
                if (armor.get(i) instanceof ItemStack stack) editor.setItem(45 + i, stack.clone());
            ItemStack offhand = kits.getItemStack("kits." + editKit + ".offhand");
            if (offhand != null) editor.setItem(49, offhand.clone());
            p.openInventory(editor);
            msg(p, "&aKit editor: fill the main area with items, slots 45-48 with helmet/chestplate/leggings/boots, and slot 49 with offhand. Close to save.");
            return true;
        }
        if (args.length == 0) { openKitMenu(p); return true; }
        String kit = args[0].toLowerCase(Locale.ROOT);
        if (!RANK_KITS.contains(kit)) { msg(sender, "&eKits: member, vip, elite, prime, pig, pig+, media, media+. Use /kit to open the kit menu."); return true; }
        boolean unlimitedKitAccess = p.hasPermission("munchysmp.owner") || p.hasPermission("munchysmp.dev");
        if (!kit.equals("member") && !p.hasPermission("munchysmp.kit." + kit) && !unlimitedKitAccess && !p.isOp()) {
            msg(p, "&cYou need the " + kit.toUpperCase(Locale.ROOT) + " rank to claim this kit."); return true;
        }
        long now = System.currentTimeMillis(); long ready = kitCooldowns.getOrDefault(p.getUniqueId(), Map.of()).getOrDefault(kit, 0L);
        if (!unlimitedKitAccess && !p.isOp() && ready > now) { msg(sender, "&cThat kit is on cooldown for " + ((ready - now + 59999) / 60000) + " minutes."); return true; }
        List<?> configured = kits.getList("kits." + kit + ".items");
        List<ItemStack> items = new ArrayList<>();
        if (configured != null) for (Object value : configured) if (value instanceof ItemStack stack && !stack.getType().isAir()) items.add(stack.clone());
        List<?> armorConfig = kits.getList("kits." + kit + ".armor");
        ItemStack[] armor = new ItemStack[4];
        if (armorConfig != null) for (int i = 0; i < Math.min(armorConfig.size(), 4); i++) if (armorConfig.get(i) instanceof ItemStack stack) armor[i] = stack.clone();
        ItemStack offhand = kits.getItemStack("kits." + kit + ".offhand");
        boolean hasArmor = Arrays.stream(armor).anyMatch(stack -> stack != null && !stack.getType().isAir());
        if (items.isEmpty() && !hasArmor && (offhand == null || offhand.getType().isAir())) { msg(p, "&cThe " + kit + " kit has not been configured yet. Ask the owner to set it up."); return true; }
        // Kits can be claimed with a non-empty inventory. Put as much as possible in
        // the player's inventory and safely drop overflow at their feet.
        for (ItemStack stack : items) giveKitItem(p, stack);
        if (hasArmor) {
            ItemStack[] currentArmor = p.getInventory().getArmorContents();
            for (int i = 0; i < armor.length; i++) {
                ItemStack kitPiece = armor[i];
                if (kitPiece == null || kitPiece.getType().isAir()) continue;
                if (currentArmor[i] == null || currentArmor[i].getType().isAir()) {
                    currentArmor[i] = kitPiece.clone();
                } else {
                    giveKitItem(p, kitPiece);
                }
            }
            p.getInventory().setArmorContents(currentArmor);
        }
        if (offhand != null && !offhand.getType().isAir()) {
            ItemStack currentOffhand = p.getInventory().getItemInOffHand();
            if (currentOffhand == null || currentOffhand.getType().isAir()) {
                p.getInventory().setItemInOffHand(offhand.clone());
            } else {
                giveKitItem(p, offhand);
            }
        }
        long cooldown = 86400L;
        kits.set("kits." + kit + ".cooldown-seconds", cooldown);
        if (!unlimitedKitAccess && !p.isOp()) {
            kitCooldowns.computeIfAbsent(p.getUniqueId(), k -> new HashMap<>()).put(kit, now + cooldown * 1000);
            cooldowns.set(p.getUniqueId() + "." + kit, now + cooldown * 1000); save(cooldowns, cooldownFile);
        }
        msg(p, "&aYou claimed the " + kit + " kit."); return true;
    }

    @EventHandler public void onKitEditorClose(org.bukkit.event.inventory.InventoryCloseEvent event) {
        String title = event.getView().getTitle();
        if (!title.startsWith(KIT_EDITOR_PREFIX)) return;
        if (!(event.getPlayer() instanceof Player player) || (!player.hasPermission("munchysmp.owner") && !player.isOp())) return;
        String kit = title.substring(KIT_EDITOR_PREFIX.length()).toLowerCase(Locale.ROOT);
        if (!RANK_KITS.contains(kit)) return;
        List<ItemStack> contents = new ArrayList<>();
        for (int i = 0; i < event.getInventory().getSize(); i++) {
            ItemStack item = (i >= 45 && i <= 49) ? null : event.getInventory().getItem(i);
            contents.add(item == null ? null : item.clone());
        }
        List<ItemStack> armor = new ArrayList<>();
        for (int i = 45; i <= 48; i++) { ItemStack item = event.getInventory().getItem(i); armor.add(item == null ? null : item.clone()); }
        ItemStack offhand = event.getInventory().getItem(49);
        kits.set("kits." + kit + ".items", contents);
        kits.set("kits." + kit + ".armor", armor);
        kits.set("kits." + kit + ".offhand", offhand == null || offhand.getType().isAir() ? null : offhand.clone());
        kits.set("kits." + kit + ".cooldown-seconds", 86400);
        save(kits, kitsFile);
        msg(player, "&aSaved the " + kit + " kit contents.");
    }

    private boolean leaderboard(CommandSender sender, String[] args) {
        String type = args.length == 0 ? "money" : args[0].toLowerCase(Locale.ROOT);
        if (!Set.of("money", "shards", "kills", "playtime").contains(type)) { msg(sender, "&e/leaderboard <money|shards|kills|playtime>"); return true; }
        List<OfflinePlayer> players = new ArrayList<>(Arrays.asList(Bukkit.getOfflinePlayers()));
        players.sort((a, b) -> Long.compare(metric(b, type), metric(a, type)));
        msg(sender, "&5&lMUNCHYSMP " + type.toUpperCase(Locale.ROOT) + " LEADERBOARD");
        int shown = 0; for (OfflinePlayer op : players) { long value = metric(op, type); if (value <= 0 && shown >= 3) continue; msg(sender, "&d#" + (++shown) + " &f" + (op.getName() == null ? op.getUniqueId().toString().substring(0, 8) : op.getName()) + " &7- &f" + (type.equals("money") ? plugin.money(value) : type.equals("playtime") ? (value / 1200) + " minutes" : MunchySMP.compactNumber(value))); if (shown == 10) break; }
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
        if (!sender.hasPermission("munchysmp.owner") && !sender.hasPermission("munchysmp.dev")) {
            msg(sender, "&cOnly the Owner and Dev can use /spawner.");
            return true;
        }
        if (args.length != 4 || !args[0].equalsIgnoreCase("give")) { msg(sender, "&e/spawner give <player> <mob> <amount>"); return true; }
        Player target = Bukkit.getPlayerExact(args[1]); EntityType type; int amount;
        try { type = EntityType.valueOf(args[2].toUpperCase(Locale.ROOT)); amount = Integer.parseInt(args[3]); } catch (Exception ex) { msg(sender, "&cInvalid mob type or amount."); return true; }
        if (target == null || !type.isAlive() || amount < 1 || amount > 64) { msg(sender, "&cPlayer must be online; amount 1-64 and mob must be a living entity."); return true; }
        ItemStack item = new ItemStack(Material.SPAWNER, amount); var meta = item.getItemMeta(); meta.setDisplayName("§5" + type.name() + " Spawner"); meta.getPersistentDataContainer().set(spawnerType, PersistentDataType.STRING, type.name()); item.setItemMeta(meta); target.getInventory().addItem(item); msg(sender, "&aGave " + amount + " " + type.name() + " spawner(s)."); return true;
    }

    @EventHandler public void onSpawnerPlace(BlockPlaceEvent event) {
        ItemStack item = event.getItemInHand(); if (event.getBlockPlaced().getType() != Material.SPAWNER || !item.hasItemMeta()) return;
        String mob = item.getItemMeta().getPersistentDataContainer().get(spawnerType, PersistentDataType.STRING); if (mob == null) return;
        Block block = event.getBlockPlaced(); if (!(block.getState() instanceof CreatureSpawner spawner)) return;
        try { spawner.setSpawnedType(EntityType.valueOf(mob)); spawner.getPersistentDataContainer().set(spawnerType, PersistentDataType.STRING, mob); spawner.getPersistentDataContainer().set(spawnerCount, PersistentDataType.INTEGER, 1); spawner.update(true, false); } catch (Exception ignored) { }
    }

    @EventHandler public void onSpawnerStack(PlayerInteractEvent event) {
        if (event.getClickedBlock() == null || event.getClickedBlock().getType() != Material.SPAWNER || event.getItem() == null || !event.getItem().hasItemMeta()) return;
        String mob = event.getItem().getItemMeta().getPersistentDataContainer().get(spawnerType, PersistentDataType.STRING); if (mob == null) return;
        if (!(event.getClickedBlock().getState() instanceof CreatureSpawner spawner)) return;
        String existing = spawner.getPersistentDataContainer().get(spawnerType, PersistentDataType.STRING); if (!mob.equals(existing)) { event.getPlayer().sendMessage("§cSpawner types must match."); return; }
        int count = spawner.getPersistentDataContainer().getOrDefault(spawnerCount, PersistentDataType.INTEGER, 1); if (count >= 10) { event.getPlayer().sendMessage("§cThis spawner is already at the 10x stack limit."); return; }
        event.setCancelled(true); int add = Math.min(event.getItem().getAmount(), 10 - count); count += add; spawner.getPersistentDataContainer().set(spawnerCount, PersistentDataType.INTEGER, count); spawner.update(true, false);
        if (event.getItem().getAmount() == add) event.getPlayer().getInventory().setItem(event.getHand(), null); else event.getItem().setAmount(event.getItem().getAmount() - add);
        event.getPlayer().sendMessage("§aSpawner upgraded to §e" + count + "x§a.");
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onStackedSpawnerSpawn(SpawnerSpawnEvent event) {
        CreatureSpawner spawner = event.getSpawner();
        if (spawner == null) return;
        // Automated shop spawners never spawn entities: they only generate stored drops.
        if (spawner.getPersistentDataContainer().has(spawnerType, PersistentDataType.STRING)) {
            event.setCancelled(true);
            return;
        }
        if (event.isCancelled()) return;
        int stack = spawner.getPersistentDataContainer().getOrDefault(spawnerCount, PersistentDataType.INTEGER, 1);
        if (stack <= 1) return;
        EntityType type = spawner.getSpawnedType();
        Location base = event.getLocation();
        // The vanilla spawn is the first mob; add at most nine more for a 10x stack.
        for (int i = 1; i < Math.min(stack, 10); i++) {
            double angle = (Math.PI * 2 * i) / Math.min(stack, 10);
            Location at = base.clone().add(Math.cos(angle) * 1.2, 0, Math.sin(angle) * 1.2);
            event.getLocation().getWorld().spawnEntity(at, type);
        }
    }

    @EventHandler public void onShardMine(BlockBreakEvent event) {
        if (event.isCancelled() || event.getPlayer().getGameMode() != GameMode.SURVIVAL) return;
        if (ThreadLocalRandom.current().nextDouble() < plugin.getConfig().getDouble("shards.drop-chance", 0.025)) {
            long amount = 1 + ThreadLocalRandom.current().nextInt(Math.max(1, plugin.getConfig().getInt("shards.max-drop", 2)));
            setShards(event.getPlayer().getUniqueId(), shardBalance(event.getPlayer().getUniqueId()) + amount);
            event.getPlayer().sendMessage("§5+" + MunchySMP.compactNumber(amount) + " Shards"); event.getPlayer().spawnParticle(Particle.PORTAL, event.getBlock().getLocation().add(.5,.5,.5), 8, .25,.25,.25,.05);
        }
    }

    @EventHandler public void onChat(AsyncPlayerChatEvent event) {
        Long until = mutedUntil.get(event.getPlayer().getUniqueId()); if (until == null) return;
        if (until <= System.currentTimeMillis()) { mutedUntil.remove(event.getPlayer().getUniqueId()); return; }
        event.setCancelled(true); event.getPlayer().sendMessage("§cYou are muted for another " + ((until - System.currentTimeMillis() + 59999) / 60000) + " minute(s).");
    }
}
