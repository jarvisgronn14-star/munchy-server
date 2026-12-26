package dev.munchysmp.core;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.util.*;

public final class AuctionHouseCommand implements CommandExecutor, TabCompleter {
    private final MunchySMP plugin;
    private final File file;
    private final YamlConfiguration data;

    public AuctionHouseCommand(MunchySMP plugin) {
        this.plugin = plugin;
        file = new File(plugin.getDataFolder(), "auction.yml");
        data = YamlConfiguration.loadConfiguration(file);
    }

    private void save() {
        try { data.save(file); }
        catch (IOException e) { plugin.getLogger().severe("Could not save auction.yml: " + e.getMessage()); }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(plugin.message("&cPlayers only."));
            return true;
        }
        if (args.length == 0 || args[0].equalsIgnoreCase("list")) {
            sender.sendMessage(plugin.message("&6Auction House &7- listings:"));
            ConfigurationSection section = data.getConfigurationSection("listings");
            if (section == null || section.getKeys(false).isEmpty()) {
                sender.sendMessage(plugin.message("&7There are no active listings."));
                return true;
            }
            for (String id : section.getKeys(false)) {
                ItemStack item = data.getItemStack("listings." + id + ".item");
                String owner = data.getString("listings." + id + ".ownerName", "Unknown");
                double price = data.getDouble("listings." + id + ".price");
                if (item != null) sender.sendMessage(MunchySMP.color("&e#" + id + " &f" + item.getAmount()
                        + "x " + item.getType().name().toLowerCase(Locale.ROOT) + " &7by " + owner
                        + " &a" + plugin.money(price) + " &8- &f/ah buy " + id));
            }
            return true;
        }
        if (args[0].equalsIgnoreCase("sell")) {
            if (args.length != 2) {
                player.sendMessage(plugin.message("&eUsage: &f/ah sell <price>"));
                return true;
            }
            double price;
            try { price = Double.parseDouble(args[1]); }
            catch (NumberFormatException e) { player.sendMessage(plugin.message("&cEnter a valid price.")); return true; }
            ItemStack hand = player.getInventory().getItemInMainHand();
            if (hand.getType().isAir() || !Double.isFinite(price) || price <= 0) {
                player.sendMessage(plugin.message("&cHold an item and enter a price above zero."));
                return true;
            }
            int max = plugin.getConfig().getInt("auction.max-listings-per-player", 10);
            long owned = data.getConfigurationSection("listings") == null ? 0 :
                    data.getConfigurationSection("listings").getKeys(false).stream()
                            .filter(id -> player.getUniqueId().toString().equals(data.getString("listings." + id + ".owner"))).count();
            if (owned >= max) {
                player.sendMessage(plugin.message("&cYou have reached your listing limit (" + max + ")."));
                return true;
            }
            String id = UUID.randomUUID().toString().substring(0, 8);
            data.set("listings." + id + ".owner", player.getUniqueId().toString());
            data.set("listings." + id + ".ownerName", player.getName());
            data.set("listings." + id + ".price", price);
            data.set("listings." + id + ".item", hand.clone());
            player.getInventory().setItemInMainHand(null);
            save();
            player.sendMessage(plugin.message("&aListed your item as &e#" + id + " &afor &e" + plugin.money(price) + "&a."));
            return true;
        }
        if (args[0].equalsIgnoreCase("buy") && args.length == 2) {
            String path = "listings." + args[1];
            ItemStack item = data.getItemStack(path + ".item");
            if (item == null) { player.sendMessage(plugin.message("&cThat listing does not exist.")); return true; }
            UUID owner;
            try { owner = UUID.fromString(data.getString(path + ".owner", "")); }
            catch (IllegalArgumentException e) { player.sendMessage(plugin.message("&cInvalid listing owner.")); return true; }
            if (owner.equals(player.getUniqueId())) { player.sendMessage(plugin.message("&cYou cannot buy your own listing.")); return true; }
            double price = data.getDouble(path + ".price");
            if (!plugin.economy().withdraw(player, price)) {
                player.sendMessage(plugin.message("&cYou don't have enough money."));
                return true;
            }
            Map<Integer, ItemStack> leftovers = player.getInventory().addItem(item);
            if (!leftovers.isEmpty()) {
                plugin.economy().deposit(player, price);
                player.sendMessage(plugin.message("&cMake room in your inventory first."));
                return true;
            }
            data.set("listings." + args[1], null);
            save();
            OfflinePlayer seller = Bukkit.getOfflinePlayer(owner);
            plugin.economy().deposit(seller, price);
            player.sendMessage(plugin.message("&aPurchased the listing for &e" + plugin.money(price) + "&a."));
            Player onlineSeller = Bukkit.getPlayer(owner);
            if (onlineSeller != null) onlineSeller.sendMessage(plugin.message("&aYour auction sold for &e" + plugin.money(price) + "&a."));
            return true;
        }
        if (args[0].equalsIgnoreCase("cancel") && args.length == 2) {
            String path = "listings." + args[1];
            if (!player.getUniqueId().toString().equals(data.getString(path + ".owner"))) {
                player.sendMessage(plugin.message("&cYou can only cancel your own listing."));
                return true;
            }
            ItemStack item = data.getItemStack(path + ".item");
            if (item != null && player.getInventory().addItem(item).isEmpty()) {
                data.set(path, null);
                save();
                player.sendMessage(plugin.message("&aListing cancelled and item returned."));
            } else player.sendMessage(plugin.message("&cMake room in your inventory first."));
            return true;
        }
        player.sendMessage(plugin.message("&eCommands: &f/ah, /ah sell <price>, /ah buy <id>, /ah cancel <id>"));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) return List.of("list", "sell", "buy", "cancel");
        return Collections.emptyList();
    }
}
