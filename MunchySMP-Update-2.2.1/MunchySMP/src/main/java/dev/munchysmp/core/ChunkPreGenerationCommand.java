package dev.munchysmp.core;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.StringUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class ChunkPreGenerationCommand implements CommandExecutor, TabCompleter {
    private final MunchySMP plugin;
    private static final int OVERWORLD_RADIUS = 75000;
    private static final int OTHER_DIMENSION_RADIUS = 25000;
    private static final int MAX_RADIUS = 75000;

    public ChunkPreGenerationCommand(MunchySMP plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof ConsoleCommandSender)
                && !sender.hasPermission("munchysmp.owner")
                && !sender.hasPermission("munchysmp.dev")) {
            sender.sendMessage(plugin.message("&cOnly the Owner and Dev can manage chunk pre-generation."));
            return true;
        }

        Plugin chunky = Bukkit.getPluginManager().getPlugin("Chunky");
        if (chunky == null || !chunky.isEnabled()) {
            sender.sendMessage(plugin.message("&cChunky is not installed or enabled. Install the Chunky plugin first."));
            sender.sendMessage(plugin.message("&7Download: &bhttps://modrinth.com/plugin/chunky"));
            return true;
        }

        if (args.length == 0) {
            help(sender, label);
            return true;
        }

        String action = args[0].toLowerCase(java.util.Locale.ROOT);
        switch (action) {
            case "start" -> start(sender, args);
            case "pause", "continue", "cancel", "progress" -> {
                if (args.length > 2 || (args.length == 2 && !isWorld(args[1]))) {
                    sender.sendMessage(plugin.message("&cUsage: /" + label + " " + action + " [world]"));
                    return true;
                }
                String suffix = args.length == 2 ? " " + args[1] : "";
                runChunky(sender, action + suffix);
            }
            default -> help(sender, label);
        }
        return true;
    }

    private void start(CommandSender sender, String[] args) {
        if (args.length > 3) {
            sender.sendMessage(plugin.message("&cUsage: /chunkypregen start [world] [radius]"));
            return;
        }
        String worldName = args.length >= 2 ? args[1] : "world";
        World world = Bukkit.getWorld(worldName);
        if (world == null && args.length < 2 && !Bukkit.getWorlds().isEmpty()) {
            world = Bukkit.getWorlds().get(0);
            worldName = world.getName();
        }
        if (world == null) {
            sender.sendMessage(plugin.message("&cWorld not found: " + worldName));
            return;
        }

        int radius = world.getEnvironment() == World.Environment.NORMAL
                ? OVERWORLD_RADIUS : OTHER_DIMENSION_RADIUS;
        if (args.length == 3) {
            try {
                radius = Integer.parseInt(args[2]);
            } catch (NumberFormatException ex) {
                sender.sendMessage(plugin.message("&cRadius must be a whole number of blocks."));
                return;
            }
        }
        if (radius < 500 || radius > MAX_RADIUS) {
            sender.sendMessage(plugin.message("&cRadius must be between 500 and " + MAX_RADIUS + " blocks."));
            return;
        }

        String[] commands = {
                "world " + world.getName(),
                "shape circle",
                "spawn",
                "radius " + radius,
                "start"
        };
        for (String subcommand : commands) {
            if (!Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "chunky " + subcommand)) {
                sender.sendMessage(plugin.message("&cChunky rejected: chunky " + subcommand));
                return;
            }
        }
        sender.sendMessage(plugin.message("&aStarted circular pre-generation in &f" + world.getName()
                + " &awith a &f" + radius + " &ablock radius."));
        sender.sendMessage(plugin.message("&7Use &f/" + "chunkypregen progress &7to check progress."));
    }

    private void runChunky(CommandSender sender, String arguments) {
        boolean accepted = Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "chunky " + arguments);
        if (!accepted) {
            sender.sendMessage(plugin.message("&cChunky could not run that command. Check the server console."));
        }
    }

    private boolean isWorld(String name) {
        return Bukkit.getWorld(name) != null;
    }

    private void help(CommandSender sender, String label) {
        sender.sendMessage(plugin.message("&eChunk pre-generation commands:"));
        sender.sendMessage(plugin.message("&f/" + label + " start [world] [radius] &7- Defaults: Overworld 75000, Nether/End 25000 blocks"));
        sender.sendMessage(plugin.message("&f/" + label + " progress [world]"));
        sender.sendMessage(plugin.message("&f/" + label + " pause [world]"));
        sender.sendMessage(plugin.message("&f/" + label + " continue [world]"));
        sender.sendMessage(plugin.message("&f/" + label + " cancel [world]"));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!(sender instanceof ConsoleCommandSender)
                && !sender.hasPermission("munchysmp.owner")
                && !sender.hasPermission("munchysmp.dev")) return Collections.emptyList();

        List<String> options = new ArrayList<>();
        if (args.length == 1) {
            options.addAll(List.of("start", "progress", "pause", "continue", "cancel"));
        } else if (args.length == 2 && args[0].equalsIgnoreCase("start")) {
            for (World world : Bukkit.getWorlds()) options.add(world.getName());
        } else if (args.length == 2 && List.of("progress", "pause", "continue", "cancel").contains(args[0].toLowerCase(java.util.Locale.ROOT))) {
            for (World world : Bukkit.getWorlds()) options.add(world.getName());
        } else if (args.length == 3 && args[0].equalsIgnoreCase("start")) {
            options.addAll(List.of("5000", "10000", "25000", "50000", "75000"));
        }
        return StringUtil.copyPartialMatches(args[args.length - 1], options, new ArrayList<>());
    }
}
