package dev.munchysmp.core;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.event.Listener;
import org.bukkit.event.EventHandler;
import org.bukkit.event.inventory.InventoryClickEvent;

import java.io.File;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.*;

public final class AuctionHouseCommand implements CommandExecutor, TabCompleter, Listener {
    private static final String GUI_TITLE = "§5§lAuction House";
    private final MunchySMP plugin;
    private final File file;
    private final YamlConfiguration data;

    public AuctionHouseCommand(MunchySMP plugin) {
        this.plugin = plugin;
        file = new File(plugin.getDataFolder(), "auction.yml");
        data = YamlConfiguration.loadConfiguration(file);
    }

    private boolean save() {
        File temp = new File(file.getParentFile(), file.getName() + ".tmp");
        try {
            data.save(temp);
            try {
                Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            return true;
        } catch (IOException e) {
            plugin.getLogger().severe("Could not safely save auction.yml: " + e.getMessage());
            try { Files.deleteIfExists(temp.toPath()); } catch (IOException ignored) { }
            return false;
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(plugin.message("&cPlayers only."));
            return true;
        }
        if (args.length == 0 || args[0].equalsIgnoreCase("list")) { openGui(player); return true; }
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
            if (!save()) {
                data.set("listings." + id, null);
                player.sendMessage(plugin.message("&cCould not save the listing. Your item was not taken."));
                return true;
            }
            // Remove the held item only after its listing is safely persisted.
            player.getInventory().setItemInMainHand(null);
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
            if (!Double.isFinite(price) || price <= 0) {
                player.sendMessage(plugin.message("&cThis listing has an invalid price. Please contact staff."));
                return true;
            }
            // Simulate the complete insertion first. Inventory#addItem can partially
            // insert before returning leftovers, which would otherwise duplicate items
            // when the purchase is refunded but the listing remains active.
            ItemStack[] before = player.getInventory().getStorageContents();
            Inventory simulated = Bukkit.createInventory(null, before.length);
            simulated.setContents(cloneContents(before));
            if (!simulated.addItem(item.clone()).isEmpty()) {
                player.sendMessage(plugin.message("&cMake room in your inventory first."));
                return true;
            }
            if (!plugin.economy().withdraw(player, price)) {
                player.sendMessage(plugin.message("&cYou don't have enough money."));
                return true;
            }
            // Persist removal before delivering the item or paying the seller. If the
            // save fails, restore the in-memory listing and refund the buyer.
            ConfigurationSection listingSection = data.getConfigurationSection("listings." + args[1]);
            Map<String, Object> listingSnapshot = listingSection == null ? null : listingToMap(listingSection);
            data.set("listings." + args[1], null);
            if (!save()) {
                data.set("listings." + args[1], listingSnapshot);
                plugin.economy().deposit(player, price);
                player.sendMessage(plugin.message("&cPurchase could not be saved. You were refunded; try again."));
                return true;
            }
            player.getInventory().setStorageContents(simulated.getStorageContents());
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
            if (item == null || item.getType().isAir()) {
                player.sendMessage(plugin.message("&cThis listing has no valid item. Please contact staff."));
                return true;
            }
            ItemStack[] before = player.getInventory().getStorageContents();
            Inventory simulated = Bukkit.createInventory(null, before.length);
            simulated.setContents(cloneContents(before));
            if (!simulated.addItem(item.clone()).isEmpty()) {
                player.sendMessage(plugin.message("&cMake room in your inventory first."));
                return true;
            }
            ConfigurationSection listingSection = data.getConfigurationSection(path);
            Map<String, Object> listingSnapshot = listingSection == null ? null : listingToMap(listingSection);
            data.set(path, null);
            if (!save()) {
                data.set(path, listingSnapshot);
                player.sendMessage(plugin.message("&cCould not save the cancellation. Your item was not returned; try again."));
                return true;
            }
            player.getInventory().setStorageContents(simulated.getStorageContents());
            player.sendMessage(plugin.message("&aListing cancelled and item returned."));
            return true;
        }
        player.sendMessage(plugin.message("&eCommands: &f/ah, /ah sell <price>, /ah buy <id>, /ah cancel <id>"));
        return true;
    }



    private Map<String, Object> listingToMap(ConfigurationSection section) {
        Map<String, Object> values = new HashMap<>();
        for (String key : section.getKeys(false)) values.put(key, section.get(key));
        return values;
    }

    private ItemStack[] cloneContents(ItemStack[] contents) {
        ItemStack[] copy = new ItemStack[contents.length];
        for (int i = 0; i < contents.length; i++) copy[i] = contents[i] == null ? null : contents[i].clone();
        return copy;
    }

    private void openGui(Player player) {
        Inventory inv = Bukkit.createInventory(null, 54, GUI_TITLE);
        ConfigurationSection section = data.getConfigurationSection("listings");
        if (section != null) {
            int slot = 0;
            for (String id : section.getKeys(false)) {
                if (slot >= 45) break;
                ItemStack stored = data.getItemStack("listings." + id + ".item");
                if (stored == null || stored.getType().isAir()) continue;
                ItemStack display = stored.clone();
                ItemMeta meta = display.getItemMeta();
                meta.setDisplayName("§f" + WorthCommand.pretty(stored.getType()));
                meta.setLore(List.of("§7Seller: §f" + data.getString("listings." + id + ".ownerName", "Unknown"),
                        "§7Price: §a" + plugin.money(data.getDouble("listings." + id + ".price")),
                        "§8Listing: " + id, "§eClick to purchase"));
                display.setItemMeta(meta); inv.setItem(slot++, display);
            }
        }
        if (section == null || section.getKeys(false).isEmpty()) inv.setItem(22, named(Material.BARRIER, "§cNo current listings", "§7Be the first to list an item with /ah sell <price>"));
        inv.setItem(49, named(Material.GOLD_INGOT, "§6Auction House", "§7List an item: §f/ah sell <price>"));
        player.openInventory(inv);
    }
    private ItemStack named(Material material, String name, String lore) {
        ItemStack item = new ItemStack(material); ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name); meta.setLore(List.of(lore)); item.setItemMeta(meta); return item;
    }
    @EventHandler public void onGuiClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || !GUI_TITLE.equals(event.getView().getTitle())) return;
        event.setCancelled(true); ItemStack clicked = event.getCurrentItem();
        if (clicked == null || !clicked.hasItemMeta() || clicked.getItemMeta().getLore() == null) return;
        for (String line : clicked.getItemMeta().getLore()) if (line.startsWith("§8Listing: ")) {
            String id = line.substring("§8Listing: ".length());
            onCommand(player, Bukkit.getPluginCommand("ah"), "ah", new String[]{"buy", id});
            if (player.isOnline()) openGui(player);
            return;
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) return List.of("list", "sell", "buy", "cancel");
        return Collections.emptyList();
    }
}
