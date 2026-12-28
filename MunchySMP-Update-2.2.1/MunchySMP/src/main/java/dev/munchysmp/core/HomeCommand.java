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
import org.bukkit.event.inventory.ClickType;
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
    private static final String GUI_TITLE = "§5§lYour Homes";
    private static final int GUI_SIZE = 54;
    private static final int MAX_HOME_SLOTS = 30;
    private static final Map<UUID, Integer> pendingHomeNames = new ConcurrentHashMap<>();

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

    private String homesPath(Player player) {
        return "homes." + player.getUniqueId();
    }

    private List<String> homeNames(Player player) {
        ConfigurationSection section = data.getConfigurationSection(homesPath(player));
        return section == null ? new ArrayList<>() : new ArrayList<>(section.getKeys(false));
    }

    private String findHomeKey(Player player, String requested) {
        for (String key : homeNames(player)) {
            if (key.equalsIgnoreCase(requested)) return key;
        }
        return null;
    }

    private String cleanName(String input) {
        String name = ChatColor.stripColor(input == null ? "" : input).trim();
        if (name.length() > 32) name = name.substring(0, 32).trim();
        if (name.isBlank() || name.contains(".") || name.contains("\\\\") || name.contains("/")) return null;
        return name;
    }

    private int[] guiSlots() {
        int[] slots = new int[MAX_HOME_SLOTS];
        int index = 0;
        // A centered 5-wide column of beds, filling the middle of the 6-row menu.
        for (int row = 0; row < 6; row++) {
            for (int column = 2; column <= 6; column++) {
                slots[index++] = row * 9 + column;
            }
        }
        return slots;
    }

    private void openHomes(Player player) {
        Inventory inv = Bukkit.createInventory(null, GUI_SIZE, GUI_TITLE);
        List<String> names = homeNames(player);
        int max = maxHomes(player);
        int[] slots = guiSlots();

        for (int i = 0; i < MAX_HOME_SLOTS; i++) {
            String home = i < names.size() ? names.get(i) : null;
            boolean set = home != null;
            boolean unlocked = i < max;
            ItemStack item = new ItemStack(set ? Material.GREEN_BED : Material.RED_BED);
            ItemMeta meta = item.getItemMeta();
            if (set) {
                Location location = data.getLocation(homesPath(player) + "." + home);
                meta.setDisplayName("§a" + home);
                List<String> lore = new ArrayList<>();
                lore.add("§7Home slot " + (i + 1) + " §8• §aSaved");
                lore.add("§eLeft-click to teleport");
                lore.add("§eRight-click to rename");
                if (location == null || location.getWorld() == null) lore.add("§cWorld unavailable");
                else lore.add("§7World: §f" + location.getWorld().getName());
                meta.setLore(lore);
            } else {
                meta.setDisplayName(unlocked ? "§cEmpty Home " + (i + 1) : "§cLocked Home " + (i + 1));
                meta.setLore(unlocked
                        ? List.of("§7This home slot is empty.", "§eClick to set a home here.")
                        : List.of("§7Your rank allows " + max + " homes.", "§cUpgrade your rank to unlock this slot."));
            }
            item.setItemMeta(meta);
            inv.setItem(slots[i], item);
        }
        player.openInventory(inv);
    }

    @EventHandler
    public void onHomeMenuClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || !GUI_TITLE.equals(event.getView().getTitle())) return;
        event.setCancelled(true);
        if (event.getClickedInventory() == null || event.getClickedInventory() != event.getView().getTopInventory()) return;

        int homeIndex = -1;
        int rawSlot = event.getRawSlot();
        int[] slots = guiSlots();
        for (int i = 0; i < slots.length; i++) {
            if (slots[i] == rawSlot) {
                homeIndex = i;
                break;
            }
        }
        if (homeIndex < 0) return;

        List<String> names = homeNames(player);
        if (homeIndex < names.size()) {
            String home = names.get(homeIndex);
            if (event.getClick() == ClickType.RIGHT) {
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

        if (homeIndex >= maxHomes(player)) {
            player.sendMessage(plugin.message("&cYour rank only allows " + maxHomes(player) + " homes."));
            return;
        }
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
        player.sendMessage(plugin.message(oldKey == null
                ? "&aHome &e" + requestedName + " &asaved."
                : "&aHome renamed to &e" + requestedName + "&a."));
        openHomes(player);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(plugin.message("&cPlayers only."));
            return true;
        }

        String sub = command.getName().toLowerCase(Locale.ROOT);
        if (sub.equals("home") && args.length == 0) {
            openHomes(player);
            return true;
        }

        String requested = args.length == 0 ? "home" : String.join(" ", args);
        String name = cleanName(requested);
        if (name == null) {
            player.sendMessage(plugin.message("&cHome names must be 1-32 characters and cannot contain dots or slashes."));
            return true;
        }
        String key = findHomeKey(player, name);

        if (sub.equals("sethome")) {
            int max = maxHomes(player);
            if (key == null && homeNames(player).size() >= max) {
                player.sendMessage(plugin.message("&cYou can only have " + max + " homes."));
                return true;
            }
            data.set(homesPath(player) + "." + (key == null ? name : key), player.getLocation());
            save();
            player.sendMessage(plugin.message("&aHome &e" + (key == null ? name : key) + " &asaved."));
            return true;
        }

        if (sub.equals("delhome")) {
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
            if (key == null) {
                player.sendMessage(plugin.message("&cThat home doesn't exist or its world is unavailable."));
                return true;
            }
            Location location = data.getLocation(homesPath(player) + "." + key);
            if (location == null || location.getWorld() == null) {
                player.sendMessage(plugin.message("&cThat home doesn't exist or its world is unavailable."));
                return true;
            }
            player.teleportAsync(location);
            player.sendMessage(plugin.message("&aTeleporting to home &e" + key + "&a..."));
            return true;
        }
        return false;
    }
}
