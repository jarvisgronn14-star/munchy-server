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
