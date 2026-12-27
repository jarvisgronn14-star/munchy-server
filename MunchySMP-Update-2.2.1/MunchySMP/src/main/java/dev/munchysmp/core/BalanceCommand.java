package dev.munchysmp.core;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.*;
import org.bukkit.entity.Player;

public final class BalanceCommand implements CommandExecutor {
    private final MunchySMP plugin;

    public BalanceCommand(MunchySMP plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length > 0 && (args[0].equalsIgnoreCase("add") || args[0].equalsIgnoreCase("remove"))) {
            if (!sender.hasPermission("munchysmp.owner") && !sender.hasPermission("munchysmp.dev")) {
                sender.sendMessage(plugin.message("&cOnly Owner and Dev can add or remove money."));
                return true;
            }
            if (args.length != 3) {
                sender.sendMessage(plugin.message("&eUsage: /bal add <amount> <player> or /bal remove <amount> <player>"));
                return true;
            }
            String action = args[0].toLowerCase(java.util.Locale.ROOT);
            String amountText = args[1];
            String playerName = args[2];
            double amount = MoneyAmount.parse(amountText);
            if (amount <= 0 || !Double.isFinite(amount)) {
                amount = MoneyAmount.parse(args[2]);
                playerName = args[1];
            }
            if (amount <= 0 || !Double.isFinite(amount)) {
                sender.sendMessage(plugin.message("&cEnter a valid positive amount, such as 500k, 1M, 1B or 1T."));
                return true;
            }
            OfflinePlayer target = Bukkit.getOfflinePlayer(playerName);
            if (!target.isOnline() && !target.hasPlayedBefore()) {
                sender.sendMessage(plugin.message("&cThat player has never joined the server."));
                return true;
            }
            double current = plugin.economy().balance(target);
            if (action.equals("add")) {
                if (!Double.isFinite(current + amount)) {
                    sender.sendMessage(plugin.message("&cThat balance would be too large."));
                    return true;
                }
                plugin.economy().deposit(target, amount);
            } else if (!plugin.economy().withdraw(target, amount)) {
                sender.sendMessage(plugin.message("&cThat player does not have enough money."));
                return true;
            }
            sender.sendMessage(plugin.message("&a" + (action.equals("add") ? "Added " : "Removed ")
                    + plugin.money(amount) + (action.equals("add") ? " to " : " from ") + target.getName()
                    + "'s balance. New balance: &e" + plugin.money(plugin.economy().balance(target))));
            if (target.isOnline()) target.getPlayer().sendMessage(plugin.message("&eThe staff " 
                    + (action.equals("add") ? "added " : "removed ") + plugin.money(amount) + " "
                    + (action.equals("add") ? "to" : "from") + " your balance."));
            return true;
        }
        OfflinePlayer target;
        if (args.length == 0) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(plugin.message("&cConsole must specify a player."));
                return true;
            }
            target = player;
        } else {
            target = Bukkit.getOfflinePlayer(args[0]);
        }
        sender.sendMessage(plugin.message("&e" + target.getName() + "'s balance: &a"
                + plugin.money(plugin.economy().balance(target))));
        return true;
    }
}
