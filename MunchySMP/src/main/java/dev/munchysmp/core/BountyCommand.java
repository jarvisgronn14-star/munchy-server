package dev.munchysmp.core;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;

import java.io.File;
import java.io.IOException;
import java.util.UUID;

public final class BountyCommand implements CommandExecutor, Listener {
    private final MunchySMP plugin;
    private final File file;
    private final YamlConfiguration data;

    public BountyCommand(MunchySMP plugin) {
        this.plugin = plugin;
        file = new File(plugin.getDataFolder(), "bounties.yml");
        data = YamlConfiguration.loadConfiguration(file);
    }

    private void save() {
        try { data.save(file); }
        catch (IOException e) { plugin.getLogger().severe("Could not save bounties.yml: " + e.getMessage()); }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) { sender.sendMessage(plugin.message("&cPlayers only.")); return true; }
        if (args.length == 1 && args[0].equalsIgnoreCase("list")) {
            ConfigurationSection section = data.getConfigurationSection("bounties");
            player.sendMessage(plugin.message("&6Active bounties:"));
            if (section == null || section.getKeys(false).isEmpty()) {
                player.sendMessage(plugin.message("&7No bounties are active."));
                return true;
            }
            section.getKeys(false).stream()
                    .sorted((a,b) -> Double.compare(data.getDouble("bounties." + b), data.getDouble("bounties." + a)))
                    .limit(10).forEach(id -> {
                        OfflinePlayer target = Bukkit.getOfflinePlayer(UUID.fromString(id));
                        player.sendMessage(MunchySMP.color("&e" + target.getName() + " &7- &a" + plugin.money(data.getDouble("bounties." + id))));
                    });
            return true;
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("set")) {
            Player target = Bukkit.getPlayerExact(args[1]);
            double amount;
            try { amount = Double.parseDouble(args[2]); }
            catch (NumberFormatException e) { player.sendMessage(plugin.message("&cEnter a valid amount.")); return true; }
            if (target == null || target.equals(player) || !Double.isFinite(amount) || amount <= 0) {
                player.sendMessage(plugin.message("&cTarget must be online, not yourself, and amount must be positive."));
                return true;
            }
            if (!plugin.economy().withdraw(player, amount)) {
                player.sendMessage(plugin.message("&cYou don't have enough money."));
                return true;
            }
            String id = target.getUniqueId().toString();
            data.set("bounties." + id, data.getDouble("bounties." + id) + amount);
            save();
            player.sendMessage(plugin.message("&aAdded &e" + plugin.money(amount) + " &ato " + target.getName() + "'s bounty."));
            target.sendMessage(plugin.message("&cA bounty of &e" + plugin.money(data.getDouble("bounties." + id)) + " &cis now on your head!"));
            return true;
        }
        player.sendMessage(plugin.message("&eUsage: &f/bounty set <online-player> <amount> &7or &f/bounty list"));
        return true;
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Player killer = victim.getKiller();
        if (killer == null || killer.equals(victim)) return;
        String id = victim.getUniqueId().toString();
        double reward = data.getDouble("bounties." + id, 0.0);
        if (reward <= 0) return;
        data.set("bounties." + id, null);
        save();
        plugin.economy().deposit(killer, reward);
        killer.sendMessage(plugin.message("&aYou claimed " + victim.getName() + "'s bounty: &e" + plugin.money(reward) + "&a!"));
        victim.sendMessage(plugin.message("&cYour bounty was claimed by " + killer.getName() + "."));
    }
}
