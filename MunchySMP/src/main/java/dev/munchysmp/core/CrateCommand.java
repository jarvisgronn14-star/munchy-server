package dev.munchysmp.core;

import org.bukkit.Material;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.NamespacedKey;
import org.bukkit.persistence.PersistentDataType;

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
                if (isCrateKey(item)) count += item.getAmount();
            player.sendMessage(plugin.message("&eYou have &6" + count + " &ecrate keys."));
            return true;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("open")) {
            ItemStack key = null;
            for (ItemStack item : player.getInventory().getStorageContents()) {
                if (isCrateKey(item)) { key = item; break; }
            }
            if (key == null) { player.sendMessage(plugin.message("&cYou need a Munchy Crate Key. Ask staff for one.")); return true; }
            String tier = key.getItemMeta().getPersistentDataContainer().get(new NamespacedKey(plugin, "crate_key_type"), PersistentDataType.STRING);
            int multiplier = tier == null || tier.equals("common_key") ? 1 : tier.equals("gold_key") ? 2 : tier.equals("mythic_key") ? 4 : 6;
            key.setAmount(key.getAmount() - 1);
            int roll = ThreadLocalRandom.current().nextInt(100);
            if (roll < 55) {
                double reward = ThreadLocalRandom.current().nextInt(250, 1001) * multiplier;
                plugin.economy().deposit(player, reward);
                player.sendMessage(plugin.message("&aCrate reward: &e" + plugin.money(reward) + "&a!"));
            } else if (roll < 85) {
                ItemStack diamonds = new ItemStack(Material.DIAMOND, ThreadLocalRandom.current().nextInt(2, 6) * multiplier);
                player.getInventory().addItem(diamonds);
                player.sendMessage(plugin.message("&aCrate reward: &b" + diamonds.getAmount() + " Diamonds&a!"));
            } else {
                ItemStack emeralds = new ItemStack(Material.EMERALD, ThreadLocalRandom.current().nextInt(8, 25) * multiplier);
                player.getInventory().addItem(emeralds);
                player.sendMessage(plugin.message("&aCrate reward: &2" + emeralds.getAmount() + " Emeralds&a!"));
            }
            return true;
        }
        player.sendMessage(plugin.message("&eUsage: &f/crate keys &7or &f/crate open"));
        return true;
    }

    private boolean isCrateKey(ItemStack item) {
        if (item == null || item.getType() != Material.TRIPWIRE_HOOK || !item.hasItemMeta() || !item.getItemMeta().hasDisplayName()) return false;
        String name = item.getItemMeta().getDisplayName();
        if (name.equals(MunchySMP.color("&6Munchy Crate Key"))) return true;
        String tier = item.getItemMeta().getPersistentDataContainer().get(new NamespacedKey(plugin, "crate_key_type"), PersistentDataType.STRING);
        return tier != null && java.util.Set.of("common_key", "gold_key", "mythic_key", "amethyst_key").contains(tier);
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
