package dev.munchysmp.core;

import org.bukkit.Material;
import org.bukkit.command.*;
import java.util.Locale;

public final class AdminCommand implements CommandExecutor, TabCompleter {
    private final MunchySMP plugin;

    public AdminCommand(MunchySMP plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("munchysmp.admin")) {
            sender.sendMessage(plugin.message("&cYou don't have permission to do that."));
            return true;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            plugin.reloadConfig();
            sender.sendMessage(plugin.message("&aConfiguration reloaded."));
            return true;
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("setworth")) {
            Material material = Material.matchMaterial(args[1]);
            double price;
            try {
                price = Double.parseDouble(args[2]);
            } catch (NumberFormatException exception) {
                sender.sendMessage(plugin.message("&cEnter a valid price."));
                return true;
            }
            if (material == null || material.isAir() || !Double.isFinite(price) || price < 0) {
                sender.sendMessage(plugin.message("&cUse a valid item and a price of 0 or more."));
                return true;
            }
            plugin.getConfig().set("worth." + material.name().toLowerCase(Locale.ROOT), price);
            plugin.saveConfig();
            sender.sendMessage(plugin.message("&aSet " + material.name().toLowerCase(Locale.ROOT)
                    + " worth to &e" + plugin.money(price) + "&a."));
            return true;
        }
        sender.sendMessage(plugin.message("&eAdmin commands: &f/munchysmp reload"));
        sender.sendMessage(plugin.message("&eSet item price: &f/munchysmp setworth <item> <price>"));
        return true;
    }

    @Override
    public java.util.List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) return java.util.List.of("reload", "setworth");
        if (args.length == 2 && args[0].equalsIgnoreCase("setworth")) {
            return java.util.List.of("bamboo", "kelp", "dried_kelp", "sugar_cane", "cactus");
        }
        return java.util.Collections.emptyList();
    }
}
