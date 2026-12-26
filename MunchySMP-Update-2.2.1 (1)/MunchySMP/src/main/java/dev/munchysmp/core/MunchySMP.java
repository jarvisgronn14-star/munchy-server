package dev.munchysmp.core;

import org.bukkit.ChatColor;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;

public final class MunchySMP extends JavaPlugin {
    private EconomyManager economy;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        applyWorthPriceUpdates();
        economy = new EconomyManager(this);

        WorthCommand worth = new WorthCommand(this);
        register("worth", worth);
        getServer().getPluginManager().registerEvents(worth, this);
        SellMultiplierManager multipliers = new SellMultiplierManager(this);
        register("multipliers", multipliers);
        SellCommand sell = new SellCommand(this, multipliers);
        register("sell", sell);
        getServer().getPluginManager().registerEvents(sell, this);
        register("bal", new BalanceCommand(this));
        register("pay", new PayCommand(this));
        register("munchysmp", new AdminCommand(this));
        AuctionHouseCommand auction = new AuctionHouseCommand(this);
        register("ah", auction);
        getServer().getPluginManager().registerEvents(auction, this);
        BountyCommand bounty = new BountyCommand(this);
        register("bounty", bounty);
        getServer().getPluginManager().registerEvents(bounty, this);
        HomeCommand homes = new HomeCommand(this);
        getServer().getPluginManager().registerEvents(homes, this);
        register("sethome", homes);
        register("home", homes);
        register("delhome", homes);
        register("rtp", new RandomTeleportCommand(this));
        OrdersCommand orders = new OrdersCommand(this);
        register("orders", orders);
        getServer().getPluginManager().registerEvents(orders, this);
        MenuCommand menu = new MenuCommand(this);
        register("menu", menu);
        getServer().getPluginManager().registerEvents(menu, this);
        CrateManager crates = new CrateManager(this);
        register("crates", crates);
        register("stats", new StatsCommand(this));
        RewardShulkerManager rewardShulkers = new RewardShulkerManager(this);
        FeatureManager features = new FeatureManager(this, rewardShulkers);
        GameplaySystems gameplay = new GameplaySystems(this);
        new AutomatedSpawnerManager(this);
        for (String command : new String[]{"shards", "eco", "kit", "leaderboard", "playershop", "spawner"}) register(command, gameplay);
        for (String command : new String[]{"setrank", "delrank", "rank", "staffmode", "vanish", "freeze", "unfreeze", "sus", "ban", "tempban", "kick", "mute", "tempmute", "unban", "unmute", "warn", "history", "staffchat", "invsee", "enderchest", "shop", "sharddrill", "afk", "spawn"}) {
            register(command, features);
        }

        getLogger().info("MunchySMP Core enabled.");
    }

    @Override
    public void onDisable() {
        if (economy != null) economy.save();
    }

    private void register(String name, org.bukkit.command.CommandExecutor executor) {
        PluginCommand command = getCommand(name);
        if (command == null) {
            getLogger().severe("Command '" + name + "' is missing from plugin.yml");
            return;
        }
        command.setExecutor(executor);
        if (executor instanceof org.bukkit.command.TabCompleter completer) {
            command.setTabCompleter(completer);
        }
    }

    public EconomyManager economy() {
        return economy;
    }

    public String message(String text) {
        String prefix = getConfig().getString("messages.prefix", "&8[&6MunchySMP&8] &r");
        return color(prefix + text);
    }

    public static String color(String text) {
        return ChatColor.translateAlternateColorCodes('&', text == null ? "" : text);
    }

    /** Applies explicitly approved economy prices to existing installations without resetting other custom prices. */
    private void applyWorthPriceUpdates() {
        getConfig().set("worth.default-price", 2.00);
        getConfig().set("worth.bamboo", 20.00);
        getConfig().set("worth.bamboo_block", 190.00);
        getConfig().set("worth.kelp", 10.00);
        getConfig().set("worth.dried_kelp", 15.00);
        getConfig().set("worth.dried_kelp_block", 185.00);
        saveConfig();
    }

    public double worth(org.bukkit.Material material) {
        if (material == null || material.isAir() || !material.isItem()) return -1.0;
        String key = "worth." + material.name().toLowerCase(java.util.Locale.ROOT);
        if (getConfig().contains(key)) return getConfig().getDouble(key, -1.0);
        return Math.max(0.0, getConfig().getDouble("worth.default-price", 0.05));
    }

    public String money(double amount) {
        String symbol = getConfig().getString("settings.currency-symbol", "$");
        return symbol + String.format(java.util.Locale.US, "%,.2f", amount);
    }
}
