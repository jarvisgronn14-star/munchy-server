package dev.munchysmp.core;

import org.bukkit.Material;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.Locale;

public final class WorthCommand implements CommandExecutor, TabCompleter {
    private final MunchySMP plugin;

    public WorthCommand(MunchySMP plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("munchysmp.worth")) {
            sender.sendMessage(plugin.message("&cYou don't have permission to use this command."));
            return true;
        }
        if (args.length == 0) {
            sender.sendMessage(plugin.message("&eUsage: &f/worth <item|hand|inventory>"));
            sender.sendMessage(plugin.message("&7Examples: &f/worth bamboo &7| &f/worth kelp"));
            return true;
        }

        if (args[0].equalsIgnoreCase("hand")) {
            if (!(sender instanceof Player player)) return playersOnly(sender);
            ItemStack hand = player.getInventory().getItemInMainHand();
            if (hand.getType().isAir()) {
                sender.sendMessage(plugin.message("&cYour main hand is empty."));
                return true;
            }
            show(sender, hand.getType(), hand.getAmount());
            return true;
        }

        if (args[0].equalsIgnoreCase("inventory") || args[0].equalsIgnoreCase("inv")) {
            if (!(sender instanceof Player player)) return playersOnly(sender);
            double total = 0;
            int pricedStacks = 0;
            for (ItemStack item : player.getInventory().getStorageContents()) {
                if (item == null || item.getType().isAir()) continue;
                double price = plugin.worth(item.getType());
                if (price < 0) continue;
                total += price * item.getAmount();
                pricedStacks++;
            }
            sender.sendMessage(plugin.message("&eYour sellable inventory is worth: &a" + plugin.money(total)
                    + " &7(" + pricedStacks + " priced stacks)"));
            return true;
        }

        String materialName = String.join("_", args).toUpperCase(Locale.ROOT);
        Material material = Material.matchMaterial(materialName);
        if (material == null || material.isAir()) {
            sender.sendMessage(plugin.message("&cUnknown item. Use a Minecraft material name, e.g. bamboo."));
            return true;
        }
        show(sender, material, 1);
        return true;
    }

    private void show(CommandSender sender, Material material, int amount) {
        double price = plugin.worth(material);
        if (price < 0) {
            sender.sendMessage(plugin.message("&c" + pretty(material) + " does not have a worth price."));
            return;
        }
        sender.sendMessage(plugin.message("&e" + pretty(material) + " &7x" + amount
                + " is worth &a" + plugin.money(price * amount)
                + " &7(&f" + plugin.money(price) + " &7each)"));
    }

    private boolean playersOnly(CommandSender sender) {
        sender.sendMessage(plugin.message("&cOnly players can use that option."));
        return true;
    }

    static String pretty(Material material) {
        String[] words = material.name().toLowerCase(Locale.ROOT).split("_");
        StringBuilder result = new StringBuilder();
        for (String word : words) {
            if (result.length() > 0) result.append(' ');
            result.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return result.toString();
    }

    @Override
    public java.util.List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) return java.util.List.of("hand", "inventory", "bamboo", "kelp", "dried_kelp", "sugar_cane");
        return java.util.Collections.emptyList();
    }
}
