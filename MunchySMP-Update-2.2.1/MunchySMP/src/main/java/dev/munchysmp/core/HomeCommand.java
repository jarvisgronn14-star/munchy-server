package dev.munchysmp.core;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class HomeCommand implements CommandExecutor, Listener {
    private static final String GUI_PREFIX = "§5§lYour Homes";
    private static final String DELETE_PREFIX = "§4§lDelete Home: ";
    private static final int GUI_SIZE = 54;
    private static final int HOMES_PER_PAGE = 15;
    private static final Map<UUID, Integer> pendingHomeNames = new ConcurrentHashMap<>();
    private static final Map<UUID, String> pendingDeletes = new ConcurrentHashMap<>();
    private final MunchySMP plugin;
    private final File file;
    private final YamlConfiguration data;

    public HomeCommand(MunchySMP plugin) {
        this.plugin = plugin;
        file = new File(plugin.getDataFolder(), "homes.yml");
        data = YamlConfiguration.loadConfiguration(file);
    }

    private void save() {
        try {
            data.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save homes.yml: " + e.getMessage());
        }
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

    private String homesPath(Player player) { return "homes." + player.getUniqueId(); }

    private List<String> homeNames(Player player) {
        ConfigurationSection section = data.getConfigurationSection(homesPath(player));
        return section == null ? new ArrayList<>() : new ArrayList<>(section.getKeys(false));
    }

    private String findHomeKey(Player player, String requested) {
        for (String key : homeNames(player)) if (key.equalsIgnoreCase(requested)) return key;
        return null;
    }

    private String cleanName(String input) {
        String name = ChatColor.stripColor(input == null ? "" : input).trim();
        if (name.length() > 32) name = name.substring(0, 32).trim();
        if (name.isBlank() || name.contains(".") || name.contains("\\") || name.contains("/")) return null;
        return name;
    }

    private int bedSlot(int localIndex) {
        int row = localIndex / 5;
        int column = localIndex % 5;
        return (row * 2) * 9 + column + 2;
    }

    private int deleteSlot(int localIndex) { return bedSlot(localIndex) + 9; }

    private ItemStack item(Material material, String name, List<String> lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        meta.setDisplayName(name);
        meta.setLore(lore);
        stack.setItemMeta(meta);
        return stack;
    }

    private void openHomes(Player player, int requestedPage) {
        int max = maxHomes(player);
        int pages = Math.max(1, (max + HOMES_PER_PAGE - 1) / HOMES_PER_PAGE);
        int page = Math.max(0, Math.min(requestedPage, pages - 1));
        Inventory inv = Bukkit.createInventory(null, GUI_SIZE, GUI_PREFIX + " §8(" + (page + 1) + "/" + pages + ")");
        List<String> names = homeNames(player);
        int firstIndex = page * HOMES_PER_PAGE;

        for (int local = 0; local < HOMES_PER_PAGE; local++) {
            int homeIndex = firstIndex + local;
            if (homeIndex >= max) continue;
            String home = homeIndex < names.size() ? names.get(homeIndex) : null;
            if (home == null) {
                inv.setItem(bedSlot(local), item(Material.RED_BED, "§cEmpty Home " + (homeIndex + 1),
                        List.of("§7No home saved in this slot.", "§eClick to set a home here.")));
            } else {
                Location location = data.getLocation(homesPath(player) + "." + home);
                inv.setItem(bedSlot(local), item(Material.GREEN_BED, "§a" + home,
                        List.of("§7Home slot " + (homeIndex + 1), "§eClick to teleport", "§eRight-click to rename",
                                location == null || location.getWorld() == null ? "§cWorld unavailable" : "§7World: §f" + location.getWorld().getName())));
                inv.setItem(deleteSlot(local), item(Material.RED_STAINED_GLASS_PANE, "§cDelete " + home,
                        List.of("§7Click to remove this home.", "§cYou will be asked to confirm.")));
            }
        }
        if (page > 0) inv.setItem(45, item(Material.ARROW, "§ePrevious Page", List.of("§7Go to page " + page)));
        inv.setItem(49, item(Material.BOOK, "§dHome Slots", List.of("§7Homes: §f" + names.size() + "§7/§f" + max,
                "§7Click a red bed to set a home.", "§7Click a green bed to teleport.")));
        if (page + 1 < pages) inv.setItem(53, item(Material.ARROW, "§eNext Page", List.of("§7Go to page " + (page + 2))));
        player.openInventory(inv);
    }

    private void openDeleteConfirmation(Player player, String home) {
        pendingDeletes.put(player.getUniqueId(), home);
        Inventory inv = Bukkit.createInventory(null, 27, DELETE_PREFIX + home);
        inv.setItem(11, item(Material.LIME_CONCRETE, "§aYes, delete it",
                List.of("§7Permanently delete the home §f" + home + "§7.")));
        inv.setItem(15, item(Material.RED_CONCRETE, "§cNo, keep it",
                List.of("§7Return to your homes.")));
        player.openInventory(inv);
    }

    @EventHandler
    public void onHomeMenuClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        String title = event.getView().getTitle();
        if (title.startsWith(DELETE_PREFIX)) {
            event.setCancelled(true);
            if (event.getClickedInventory() != event.getView().getTopInventory()) return;
            String home = pendingDeletes.get(player.getUniqueId());
            if (home == null) return;
            if (event.getRawSlot() == 11) {
                pendingDeletes.remove(player.getUniqueId());
                data.set(homesPath(player) + "." + home, null);
                save();
                player.sendMessage(plugin.message("&aHome &e" + home + " &adeleted."));
                openHomes(player, 0);
            } else if (event.getRawSlot() == 15) {
                pendingDeletes.remove(player.getUniqueId());
                openHomes(player, 0);
            }
            return;
        }
        if (!title.startsWith(GUI_PREFIX)) return;
        event.setCancelled(true);
        if (event.getClickedInventory() != event.getView().getTopInventory()) return;

        int page = 0;
        try {
            String suffix = title.substring(title.lastIndexOf('(') + 1, title.lastIndexOf('/'));
            page = Integer.parseInt(suffix) - 1;
        } catch (Exception ignored) { }
        int slot = event.getRawSlot();
        if (slot == 45) { openHomes(player, page - 1); return; }
        if (slot == 53) { openHomes(player, page + 1); return; }

        int local = -1;
        boolean deleteAction = false;
        for (int i = 0; i < HOMES_PER_PAGE; i++) {
            if (slot == bedSlot(i)) { local = i; break; }
            if (slot == deleteSlot(i)) { local = i; deleteAction = true; break; }
        }
        if (local < 0) return;
        int homeIndex = page * HOMES_PER_PAGE + local;
        List<String> names = homeNames(player);
        if (deleteAction) {
            if (homeIndex < names.size()) openDeleteConfirmation(player, names.get(homeIndex));
            return;
        }
        if (homeIndex < names.size()) {
            String home = names.get(homeIndex);
            if (event.isRightClick()) {
                pendingHomeNames.put(player.getUniqueId(), homeIndex);
                player.closeInventory();
                player.sendMessage(plugin.message("&eType the new name for &a" + home + "&e in chat. Type &ccancel&e to stop."));
                return;
            }
            Location location = data.getLocation(homesPath(player) + "." + home);
            if (location == null || location.getWorld() == null) {
                player.sendMessage(plugin.message("&cThat home is unavailable."));
                return;
            }
            player.closeInventory();
            player.teleportAsync(location).thenAccept(success -> {
                if (success) player.sendMessage(plugin.message("&aTeleported to home &e" + home + "&a."));
            });
            return;
        }
        if (homeIndex >= maxHomes(player)) return;
        pendingHomeNames.put(player.getUniqueId(), homeIndex);
        player.closeInventory();
        player.sendMessage(plugin.message("&eType a name for this home in chat. Type &ccancel&e to stop."));
    }

    @EventHandler
    public void onHomeNameChat(AsyncPlayerChatEvent event) {
        Player player = event.getPlayer();
        Integer homeIndex = pendingHomeNames.remove(player.getUniqueId());
        if (homeIndex == null) return;
        event.setCancelled(true);
        String typed = event.getMessage().trim();
        if (typed.equalsIgnoreCase("cancel")) {
            player.sendMessage(plugin.message("&cHome naming cancelled."));
            return;
        }
        String name = cleanName(typed);
        if (name == null) {
            player.sendMessage(plugin.message("&cChoose a name up to 32 characters. Dots and slashes aren't allowed."));
            pendingHomeNames.put(player.getUniqueId(), homeIndex);
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> saveHomeInSlot(player, homeIndex, name));
    }

    private void saveHomeInSlot(Player player, int homeIndex, String requestedName) {
        List<String> names = homeNames(player);
        String oldKey = homeIndex < names.size() ? names.get(homeIndex) : null;
        String existingKey = findHomeKey(player, requestedName);
        if (existingKey != null && !existingKey.equals(oldKey)) {
            player.sendMessage(plugin.message("&cYou already have a home with that name."));
            return;
        }
        if (oldKey != null) data.set(homesPath(player) + "." + oldKey, null);
        data.set(homesPath(player) + "." + requestedName, player.getLocation());
        save();
        player.sendMessage(plugin.message(oldKey == null ? "&aHome &e" + requestedName + " &asaved." : "&aHome renamed to &e" + requestedName + "&a."));
        openHomes(player, homeIndex / HOMES_PER_PAGE);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(plugin.message("&cPlayers only."));
            return true;
        }
        String sub = command.getName().toLowerCase(Locale.ROOT);
        if (sub.equals("home") && args.length == 0) {
            openHomes(player, 0);
            return true;
        }
        if (sub.equals("homeset") || sub.equals("sethome")) {
            if (args.length == 0) {
                player.sendMessage(plugin.message("&cUsage: /homeset <name>"));
                return true;
            }
            String name = cleanName(String.join(" ", args));
            if (name == null) {
                player.sendMessage(plugin.message("&cHome names must be 1-32 characters and cannot contain dots or slashes."));
                return true;
            }
            String key = findHomeKey(player, name);
            int max = maxHomes(player);
            if (key == null && homeNames(player).size() >= max) {
                player.sendMessage(plugin.message("&cYour rank allows a maximum of " + max + " homes."));
                return true;
            }
            data.set(homesPath(player) + "." + (key == null ? name : key), player.getLocation());
            save();
            player.sendMessage(plugin.message("&aHome &e" + (key == null ? name : key) + " &asaved."));
            return true;
        }
        if (sub.equals("delhome")) {
            if (args.length == 0) {
                player.sendMessage(plugin.message("&cUsage: /delhome <name>"));
                return true;
            }
            String key = findHomeKey(player, String.join(" ", args));
            if (key == null) {
                player.sendMessage(plugin.message("&cThat home doesn't exist."));
                return true;
            }
            data.set(homesPath(player) + "." + key, null);
            save();
            player.sendMessage(plugin.message("&aHome &e" + key + " &adeleted."));
            return true;
        }
        if (sub.equals("home")) {
            if (args.length == 0) { openHomes(player, 0); return true; }
            String key = findHomeKey(player, String.join(" ", args));
            if (key == null) {
                player.sendMessage(plugin.message("&cThat home doesn't exist."));
                return true;
            }
            Location location = data.getLocation(homesPath(player) + "." + key);
            if (location == null || location.getWorld() == null) {
                player.sendMessage(plugin.message("&cThat home is unavailable."));
                return true;
            }
            player.teleportAsync(location);
            player.sendMessage(plugin.message("&aTeleporting to home &e" + key + "&a..."));
            return true;
        }
        return false;
    }
}
