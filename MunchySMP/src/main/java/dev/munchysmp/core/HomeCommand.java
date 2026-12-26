package dev.munchysmp.core;

import org.bukkit.Location;
import org.bukkit.command.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.util.Locale;

public final class HomeCommand implements CommandExecutor {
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

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) { sender.sendMessage(plugin.message("&cPlayers only.")); return true; }
        String sub = command.getName().toLowerCase(Locale.ROOT);
        String name = args.length == 0 ? "home" : args[0].toLowerCase(Locale.ROOT);
        String path = "homes." + player.getUniqueId() + "." + name;
        if (sub.equals("sethome")) {
            int max = plugin.getConfig().getInt("homes.max-homes", 3);
            if (!data.contains(path) && data.getConfigurationSection("homes." + player.getUniqueId()) != null
                    && data.getConfigurationSection("homes." + player.getUniqueId()).getKeys(false).size() >= max) {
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
