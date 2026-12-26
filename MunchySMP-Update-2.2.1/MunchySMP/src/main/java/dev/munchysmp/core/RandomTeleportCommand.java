package dev.munchysmp.core;

import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.Player;

import java.util.concurrent.ThreadLocalRandom;

public final class RandomTeleportCommand implements CommandExecutor {
    private final MunchySMP plugin;

    public RandomTeleportCommand(MunchySMP plugin) { this.plugin = plugin; }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) { sender.sendMessage(plugin.message("&cPlayers only.")); return true; }
        String destination = args.length == 0 ? "overworld" : args[0].toLowerCase(java.util.Locale.ROOT);
        World.Environment environment = switch (destination) {
            case "overworld", "world" -> World.Environment.NORMAL;
            case "nether" -> World.Environment.NETHER;
            case "end", "the_end" -> World.Environment.THE_END;
            default -> null;
        };
        if (environment == null) {
            player.sendMessage(plugin.message("&eUsage: /rtp <overworld|nether|end>"));
            return true;
        }
        World world = Bukkit.getWorlds().stream().filter(w -> w.getEnvironment() == environment).findFirst().orElse(null);
        if (world == null) {
            player.sendMessage(plugin.message("&cThat dimension is not loaded on this server."));
            return true;
        }
        int radius = Math.max(100, plugin.getConfig().getInt("rtp.radius", 5000));
        int attempts = Math.max(5, plugin.getConfig().getInt("rtp.attempts", 30));
        for (int i = 0; i < attempts; i++) {
            int x = ThreadLocalRandom.current().nextInt(-radius, radius + 1);
            int z = ThreadLocalRandom.current().nextInt(-radius, radius + 1);
            int y = world.getHighestBlockYAt(x, z);
            Location landing = new Location(world, x + 0.5, y + 1.0, z + 0.5);
            Material ground = world.getBlockAt(x, y, z).getType();
            if (!ground.isSolid() || ground == Material.LAVA || ground == Material.MAGMA_BLOCK
                    || ground == Material.CACTUS || ground == Material.FIRE || ground == Material.SOUL_FIRE) continue;
            if (!world.getBlockAt(x, y + 1, z).isPassable() || !world.getBlockAt(x, y + 2, z).isPassable()) continue;
            player.teleportAsync(landing);
            player.sendMessage(plugin.message("&aFinding a safe random location..."));
            return true;
        }
        player.sendMessage(plugin.message("&cCouldn't find a safe location. Try again."));
        return true;
    }
}
