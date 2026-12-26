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
        World world = player.getWorld();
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
