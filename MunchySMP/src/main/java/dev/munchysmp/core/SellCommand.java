package dev.munchysmp.core;

import org.bukkit.Material;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public final class SellCommand implements CommandExecutor {
    private final MunchySMP plugin;

    public SellCommand(MunchySMP plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(plugin.message("&cOnly players can use this command."));
            return true;
        }
        if (!player.hasPermission("munchysmp.sell")) {
            player.sendMessage(plugin.message("&cYou don't have permission to sell items."));
            return true;
        }
        if (args.length != 1 || (!args[0].equalsIgnoreCase("hand") && !args[0].equalsIgnoreCase("all"))) {
            player.sendMessage(plugin.message("&eUsage: &f/sell <hand|all>"));
            return true;
        }

        double total = 0.0;
        int itemsSold = 0;

        if (args[0].equalsIgnoreCase("hand")) {
            ItemStack hand = player.getInventory().getItemInMainHand();
            if (hand.getType().isAir()) {
                player.sendMessage(plugin.message("&cYour main hand is empty."));
                return true;
            }
            double price = plugin.worth(hand.getType());
            if (price < 0) {
                player.sendMessage(plugin.message("&cThat item cannot be sold."));
                return true;
            }
            total = price * hand.getAmount();
            itemsSold = hand.getAmount();
            player.getInventory().setItemInMainHand(null);
        } else {
            ItemStack[] contents = player.getInventory().getStorageContents();
            for (int slot = 0; slot < contents.length; slot++) {
                ItemStack item = contents[slot];
                if (item == null || item.getType().isAir()) continue;
                double price = plugin.worth(item.getType());
                if (price < 0) continue;
                total += price * item.getAmount();
                itemsSold += item.getAmount();
                contents[slot] = null;
            }
            player.getInventory().setStorageContents(contents);
        }

        if (itemsSold == 0) {
            player.sendMessage(plugin.message("&cYou don't have any items with a configured sell price."));
            return true;
        }
        plugin.economy().deposit(player, total);
        player.sendMessage(plugin.message("&aSold " + itemsSold + " items for &e" + plugin.money(total) + "&a."));
        return true;
    }
}
