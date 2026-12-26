package dev.munchysmp.core;

import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.UUID;

public final class EconomyManager {
    private final MunchySMP plugin;
    private final File file;
    private YamlConfiguration data;

    public EconomyManager(MunchySMP plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "balances.yml");
        if (!file.exists()) {
            try {
                plugin.getDataFolder().mkdirs();
                file.createNewFile();
            } catch (IOException exception) {
                plugin.getLogger().severe("Could not create balances.yml: " + exception.getMessage());
            }
        }
        data = YamlConfiguration.loadConfiguration(file);
    }

    public double balance(OfflinePlayer player) {
        return data.getDouble(player.getUniqueId().toString(),
                plugin.getConfig().getDouble("settings.starting-balance", 0.0));
    }

    public void setBalance(OfflinePlayer player, double amount) {
        data.set(player.getUniqueId().toString(), Math.max(0.0, amount));
        save();
    }

    public void deposit(OfflinePlayer player, double amount) {
        setBalance(player, balance(player) + amount);
    }

    public boolean withdraw(OfflinePlayer player, double amount) {
        double current = balance(player);
        if (amount <= 0 || current + 0.000001 < amount) return false;
        setBalance(player, current - amount);
        return true;
    }

    public void save() {
        try {
            data.save(file);
        } catch (IOException exception) {
            plugin.getLogger().severe("Could not save balances.yml: " + exception.getMessage());
        }
    }
}
