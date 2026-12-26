package dev.munchysmp.core;

import org.bukkit.Material;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.concurrent.ThreadLocalRandom;

public final class CrateCommand implements CommandExecutor {
    private final MunchySMP plugin;

    public CrateCommand(MunchySMP plugin) { this.plugin = plugin; }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 2 && args[0].equalsIgnoreCase("give") && sender.hasPermission("munchysmp.admin")) {
            Player target = org.bukkit.Bukkit.getPlayerExact(args[1]);
            if (target == null) { sender.sendMessage(plugin.message("&cPlayer must be online.")); return true; }
            target.getInventory().addItem(createKey());
            target.sendMessage(plugin.message("&aYou received a crate key."));
            sender.sendMessage(plugin.message("&aGave a crate key to " + target.getName() + "."));
            return true;
        }
        if (!(sender instanceof Player player)) { sender.sendMessage(plugin.message("&cPlayers only.")); return true; }
        if (args.length == 1 && args[0].equalsIgnoreCase("keys")) {
            int count = 0;
            for (ItemStack item : player.getInventory().getStorageContents())
                if (item != null && item.getType() == Material.TRIPWIRE_HOOK && item.hasItemMeta()
                        && item.getItemMeta().hasDisplayName()
                        && item.getItemMeta().getDisplayName().equals(MunchySMP.color("&6Munchy Crate Key"))) count += item.getAmount();
            player.sendMessage(plugin.message("&eYou have &6" + count + " &ecrate keys."));
            return true;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("open")) {
            ItemStack key = null;
            for (ItemStack item : player.getInventory().getStorageContents()) {
                if (item != null && item.getType() == Material.TRIPWIRE_HOOK && item.hasItemMeta()
                        && item.getItemMeta().hasDisplayName()
                        && item.getItemMeta().getDisplayName().equals(MunchySMP.color("&6Munchy Crate Key"))) {
                    key = item; break;
                }
            }
            if (key == null) { player.sendMessage(plugin.message("&cYou need a Munchy Crate Key. Ask staff for one.")); return true; }
            key.setAmount(key.getAmount() - 1);
            int roll = ThreadLocalRandom.current().nextInt(100);
            if (roll < 55) {
                double reward = ThreadLocalRandom.current().nextInt(250, 1001);
                plugin.economy().deposit(player, reward);
                player.sendMessage(plugin.message("&aCrate reward: &e" + plugin.money(reward) + "&a!"));
            } else if (roll < 85) {
                ItemStack diamonds = new ItemStack(Material.DIAMOND, ThreadLocalRandom.current().nextInt(2, 6));
                player.getInventory().addItem(diamonds);
                player.sendMessage(plugin.message("&aCrate reward: &b" + diamonds.getAmount() + " Diamonds&a!"));
            } else {
                ItemStack emeralds = new ItemStack(Material.EMERALD, ThreadLocalRandom.current().nextInt(8, 25));
                player.getInventory().addItem(emeralds);
                player.sendMessage(plugin.message("&aCrate reward: &2" + emeralds.getAmount() + " Emeralds&a!"));
            }
            return true;
        }
        player.sendMessage(plugin.message("&eUsage: &f/crate keys &7or &f/crate open"));
        return true;
    }

    public static ItemStack createKey() {
        ItemStack key = new ItemStack(Material.TRIPWIRE_HOOK);
        org.bukkit.inventory.meta.ItemMeta meta = key.getItemMeta();
        meta.setDisplayName(MunchySMP.color("&6Munchy Crate Key"));
        meta.setLore(java.util.List.of(MunchySMP.color("&7Use with &f/crate open")));
        key.setItemMeta(meta);
        return key;
    }
}
