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
        economy = new EconomyManager(this);

        register("worth", new WorthCommand(this));
        register("sell", new SellCommand(this));
        register("bal", new BalanceCommand(this));
        register("pay", new PayCommand(this));
        register("munchysmp", new AdminCommand(this));
        AuctionHouseCommand auction = new AuctionHouseCommand(this);
        register("ah", auction);
        BountyCommand bounty = new BountyCommand(this);
        register("bounty", bounty);
        getServer().getPluginManager().registerEvents(bounty, this);
        HomeCommand homes = new HomeCommand(this);
        register("sethome", homes);
        register("home", homes);
        register("delhome", homes);
        register("rtp", new RandomTeleportCommand(this));
        register("crate", new CrateCommand(this));
        FeatureManager features = new FeatureManager(this);
        GameplaySystems gameplay = new GameplaySystems(this);
        for (String command : new String[]{"shards", "kit", "leaderboard", "playershop", "spawner"}) register(command, gameplay);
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

    public double worth(org.bukkit.Material material) {
        return getConfig().getDouble("worth." + material.name().toLowerCase(java.util.Locale.ROOT), -1.0);
    }

    public String money(double amount) {
        String symbol = getConfig().getString("settings.currency-symbol", "$");
        return symbol + String.format(java.util.Locale.US, "%,.2f", amount);
    }
}
