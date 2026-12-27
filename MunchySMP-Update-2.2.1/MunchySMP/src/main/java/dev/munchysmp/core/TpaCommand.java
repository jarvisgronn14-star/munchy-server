package dev.munchysmp.core;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class TpaCommand implements CommandExecutor, TabCompleter {
    private enum Type { TO_PLAYER, HERE }
    private record Request(UUID requester, UUID target, Type type, long expiresAt) {}

    private final MunchySMP plugin;
    private final Map<UUID, Request> incoming = new ConcurrentHashMap<>();
    private final Map<UUID, Long> cooldowns = new ConcurrentHashMap<>();
    private final Set<UUID> disabled = ConcurrentHashMap.newKeySet();
    private final BukkitTask cleanupTask;

    public TpaCommand(MunchySMP plugin) {
        this.plugin = plugin;
        this.cleanupTask = Bukkit.getScheduler().runTaskTimer(plugin, this::expireRequests, 20L, 20L);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(ChatColor.RED + "Only players can use this command.");
            return true;
        }
        String name = command.getName().toLowerCase(Locale.ROOT);
        switch (name) {
            case "tpa", "tpahere" -> sendRequest(player, args, name.equals("tpahere") ? Type.HERE : Type.TO_PLAYER);
            case "tpaccept" -> accept(player, args);
            case "tpdeny" -> deny(player, args);
            case "tpcancel" -> cancel(player);
            case "tpatoggle" -> toggle(player);
            default -> player.sendMessage(ChatColor.RED + "Unknown teleport command.");
        }
        return true;
    }

    private void sendRequest(Player requester, String[] args, Type type) {
        if (args.length != 1) {
            requester.sendMessage(ChatColor.YELLOW + "Usage: /" + (type == Type.HERE ? "tpahere" : "tpa") + " <player>");
            return;
        }
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null) {
            requester.sendMessage(ChatColor.RED + "That player is not online.");
            return;
        }
        if (target.equals(requester)) {
            requester.sendMessage(ChatColor.RED + "You cannot send a teleport request to yourself.");
            return;
        }
        if (disabled.contains(target.getUniqueId())) {
            requester.sendMessage(ChatColor.RED + target.getName() + " has teleport requests disabled.");
            return;
        }
        long now = System.currentTimeMillis();
        long readyAt = cooldowns.getOrDefault(requester.getUniqueId(), 0L);
        if (readyAt > now) {
            requester.sendMessage(ChatColor.RED + "Please wait " + ((readyAt - now + 999) / 1000) + "s before sending another request.");
            return;
        }
        Request request = new Request(requester.getUniqueId(), target.getUniqueId(), type, now + 60_000L);
        incoming.put(target.getUniqueId(), request);
        cooldowns.put(requester.getUniqueId(), now + 5_000L);

        if (type == Type.TO_PLAYER) {
            requester.sendMessage(ChatColor.GREEN + "Teleport request sent to " + target.getName() + ".");
            target.sendMessage(ChatColor.YELLOW + requester.getName() + " wants to teleport to you.");
        } else {
            requester.sendMessage(ChatColor.GREEN + "Teleport-here request sent to " + target.getName() + ".");
            target.sendMessage(ChatColor.YELLOW + requester.getName() + " wants you to teleport to them.");
        }
        target.sendMessage(ChatColor.GREEN + "Use /tpaccept to accept or /tpdeny to deny. Expires in 60 seconds.");
    }

    private void accept(Player target, String[] args) {
        Request request = incoming.get(target.getUniqueId());
        if (request == null || request.expiresAt() <= System.currentTimeMillis()) {
            incoming.remove(target.getUniqueId());
            target.sendMessage(ChatColor.RED + "You have no pending teleport requests.");
            return;
        }
        Player requester = Bukkit.getPlayer(request.requester());
        if (requester == null) {
            incoming.remove(target.getUniqueId());
            target.sendMessage(ChatColor.RED + "That player is no longer online.");
            return;
        }
        if (!incoming.remove(target.getUniqueId(), request)) return;

        if (request.type() == Type.TO_PLAYER) {
            requester.teleport(target);
            requester.sendMessage(ChatColor.GREEN + "Teleporting to " + target.getName() + ".");
            target.sendMessage(ChatColor.GREEN + requester.getName() + " is teleporting to you.");
        } else {
            target.teleport(requester);
            target.sendMessage(ChatColor.GREEN + "Teleporting to " + requester.getName() + ".");
            requester.sendMessage(ChatColor.GREEN + target.getName() + " is teleporting to you.");
        }
    }

    private void deny(Player target, String[] args) {
        Request request = incoming.remove(target.getUniqueId());
        if (request == null) {
            target.sendMessage(ChatColor.RED + "You have no pending teleport requests.");
            return;
        }
        Player requester = Bukkit.getPlayer(request.requester());
        target.sendMessage(ChatColor.YELLOW + "Teleport request denied.");
        if (requester != null) requester.sendMessage(ChatColor.RED + target.getName() + " denied your teleport request.");
    }

    private void cancel(Player requester) {
        boolean removed = incoming.entrySet().removeIf(entry -> entry.getValue().requester().equals(requester.getUniqueId()));
        requester.sendMessage(removed ? ChatColor.GREEN + "Your pending teleport request was cancelled." : ChatColor.RED + "You have no pending request to cancel.");
    }

    private void toggle(Player player) {
        UUID id = player.getUniqueId();
        if (disabled.remove(id)) player.sendMessage(ChatColor.GREEN + "Teleport requests are now enabled.");
        else {
            disabled.add(id);
            incoming.remove(id);
            player.sendMessage(ChatColor.YELLOW + "Teleport requests are now disabled.");
        }
    }

    private void expireRequests() {
        long now = System.currentTimeMillis();
        for (Map.Entry<UUID, Request> entry : incoming.entrySet()) {
            Request request = entry.getValue();
            if (request.expiresAt() <= now && incoming.remove(entry.getKey(), request)) {
                Player target = Bukkit.getPlayer(entry.getKey());
                Player requester = Bukkit.getPlayer(request.requester());
                if (target != null) target.sendMessage(ChatColor.RED + "Teleport request expired.");
                if (requester != null) requester.sendMessage(ChatColor.RED + "Your teleport request expired.");
            }
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1 || !(command.getName().equalsIgnoreCase("tpa") || command.getName().equalsIgnoreCase("tpahere"))) return Collections.emptyList();
        String prefix = args[0].toLowerCase(Locale.ROOT);
        return Bukkit.getOnlinePlayers().stream().map(Player::getName)
                .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(prefix)).sorted().toList();
    }
}
