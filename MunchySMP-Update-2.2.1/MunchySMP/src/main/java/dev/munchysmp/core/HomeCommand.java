package dev.munchysmp.core;

import org.bukkit.Location;
import org.bukkit.command.*;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.util.Locale;

public final class HomeCommand implements CommandExecutor, Listener {
    private static final String GUI_TITLE = "§5§lYour Homes";
    private final MunchySMP plugin;
    private final File file;
    private final YamlConfiguration data;

    public HomeCommand(MunchySMP plugin) {
        this.plugin = plugin;
        file = new File(plugin.getDataFolder(), "homes.yml");
        data = YamlConfiguration.loadConfiguration(file);
    }

    private void save() {
        try { data.save(file); }
        catch (IOException e) { plugin.getLogger().severe("Could not save homes.yml: " + e.getMessage()); }
    }

    private int maxHomes(Player player) {
        File ranksFile = new File(plugin.getDataFolder(), "ranks.yml");
        YamlConfiguration ranks = YamlConfiguration.loadConfiguration(ranksFile);
        String rank = ranks.getString(player.getUniqueId().toString(), "default").toLowerCase(Locale.ROOT);
        return switch (rank) {
            case "owner", "dev", "pig+" -> 30;
            case "sradmin", "admin", "srmod", "mod", "srhelper", "helper", "media+" -> 25;
            case "pig", "media" -> 20;
            case "prime" -> 15;
            case "elite" -> 12;
            case "vip" -> 7;
            default -> 3;
        };
    }


    private void openHomes(Player player) {
        Inventory inv = Bukkit.createInventory(null, 27, GUI_TITLE);
        ConfigurationSection section = data.getConfigurationSection("homes." + player.getUniqueId());
        if (section != null) {
            int slot = 10;
            for (String home : section.getKeys(false)) {
                if (slot > 16) break;
                ItemStack item = new ItemStack(Material.ENDER_PEARL);
                ItemMeta meta = item.getItemMeta();
                meta.setDisplayName("§d" + home);
                Location loc = data.getLocation("homes." + player.getUniqueId() + "." + home);
                meta.setLore(java.util.List.of("§7" + (loc == null || loc.getWorld() == null ? "World unavailable" : loc.getWorld().getName()), "§aClick to teleport"));
                item.setItemMeta(meta); inv.setItem(slot++, item);
            }
        }
        if (section == null || section.getKeys(false).isEmpty()) {
            ItemStack empty = new ItemStack(Material.BARRIER); ItemMeta meta = empty.getItemMeta();
            meta.setDisplayName("§cNo homes saved"); meta.setLore(java.util.List.of("§7Use /sethome <name> to save one.")); empty.setItemMeta(meta); inv.setItem(13, empty);
        }
        player.openInventory(inv);
    }

    @EventHandler public void onHomeMenuClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || !GUI_TITLE.equals(event.getView().getTitle())) return;
        event.setCancelled(true);
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || !clicked.hasItemMeta() || clicked.getItemMeta().getDisplayName() == null) return;
        String home = ChatColor.stripColor(clicked.getItemMeta().getDisplayName());
        String path = "homes." + player.getUniqueId() + "." + home;
        Location location = data.getLocation(path);
        if (location == null || location.getWorld() == null) { player.sendMessage(plugin.message("&cThat home is unavailable.")); return; }
        player.closeInventory();
        player.teleportAsync(location).thenAccept(success -> { if (success) player.sendMessage(plugin.message("&aTeleported to home &e" + home + "&a.")); });
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) { sender.sendMessage(plugin.message("&cPlayers only.")); return true; }
        String sub = command.getName().toLowerCase(Locale.ROOT);
        String name = args.length == 0 ? "home" : args[0].toLowerCase(Locale.ROOT);
        String path = "homes." + player.getUniqueId() + "." + name;
        if (sub.equals("sethome")) {
            int max = maxHomes(player);
            ConfigurationSection existingHomes = data.getConfigurationSection("homes." + player.getUniqueId());
            if (!data.contains(path) && existingHomes != null
                    && existingHomes.getKeys(false).size() >= max) {
                player.sendMessage(plugin.message("&cYou can only have " + max + " homes."));
                return true;
            }
            data.set(path, player.getLocation());
            save();
            player.sendMessage(plugin.message("&aHome &e" + name + " &asaved."));
            return true;
        }
        if (sub.equals("delhome")) {
            if (!data.contains(path)) { player.sendMessage(plugin.message("&cThat home doesn't exist.")); return true; }
            data.set(path, null);
            save();
            player.sendMessage(plugin.message("&aHome &e" + name + " &adeleted."));
            return true;
        }
        if (sub.equals("home") && args.length == 0) { openHomes(player); return true; }
        if (sub.equals("home")) {
            Location location = data.getLocation(path);
            if (location == null || location.getWorld() == null) {
                player.sendMessage(plugin.message("&cThat home doesn't exist or its world is unavailable."));
                return true;
            }
            player.teleportAsync(location);
            player.sendMessage(plugin.message("&aTeleporting to home &e" + name + "&a..."));
            return true;
        }
        return false;
    }
}
