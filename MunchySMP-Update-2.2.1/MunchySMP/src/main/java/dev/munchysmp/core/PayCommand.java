package dev.munchysmp.core;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.*;
import org.bukkit.entity.Player;

public final class PayCommand implements CommandExecutor {
    private final MunchySMP plugin;

    public PayCommand(MunchySMP plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(plugin.message("&cOnly players can use this command."));
            return true;
        }
        if (args.length != 2) {
            player.sendMessage(plugin.message("&eUsage: &f/pay <player> <amount>"));
            return true;
        }
        OfflinePlayer target = Bukkit.getOfflinePlayer(args[0]);
        if (!target.isOnline() && !target.hasPlayedBefore()) {
            player.sendMessage(plugin.message("&cThat player has never joined the server."));
            return true;
        }
        if (target.getUniqueId().equals(player.getUniqueId())) {
            player.sendMessage(plugin.message("&cYou cannot pay yourself."));
            return true;
        }
        double amount;
        try {
            amount = MoneyAmount.parse(args[1]);
        } catch (NumberFormatException exception) {
            player.sendMessage(plugin.message("&cEnter a valid amount."));
            return true;
        }
        double minimum = plugin.getConfig().getDouble("settings.minimum-pay", 1.0);
        if (!Double.isFinite(amount) || amount < minimum) {
            player.sendMessage(plugin.message("&cThe minimum payment is " + plugin.money(minimum) + "."));
            return true;
        }
        if (!plugin.economy().withdraw(player, amount)) {
            player.sendMessage(plugin.message("&cYou don't have enough money."));
            return true;
        }
        plugin.economy().deposit(target, amount);
        player.sendMessage(plugin.message("&aYou paid &e" + target.getName() + " " + plugin.money(amount) + "&a."));
        if (target.isOnline()) {
            target.getPlayer().sendMessage(plugin.message("&aYou received &e" + plugin.money(amount) + " &afrom &e" + player.getName() + "&a."));
        }
        return true;
    }
}