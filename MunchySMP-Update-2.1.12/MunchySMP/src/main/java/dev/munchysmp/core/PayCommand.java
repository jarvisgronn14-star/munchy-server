package dev.munchysmp.core;

import org.bukkit.Bukkit;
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
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null) {
            player.sendMessage(plugin.message("&cThat player must be online."));
            return true;
        }
        if (target.equals(player)) {
            player.sendMessage(plugin.message("&cYou cannot pay yourself."));
            return true;
        }
        double amount;
        try {
            amount = Double.parseDouble(args[1]);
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
        target.sendMessage(plugin.message("&aYou received &e" + plugin.money(amount) + " &afrom &e" + player.getName() + "&a."));
        return true;
    }
}
