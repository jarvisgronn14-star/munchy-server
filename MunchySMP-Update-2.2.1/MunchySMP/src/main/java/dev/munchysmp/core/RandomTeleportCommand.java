package dev.munchysmp.core;

import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

public final class RandomTeleportCommand implements CommandExecutor, Listener {
    private static final String MENU_TITLE = "§5§lRandom Teleport";
    private final MunchySMP plugin;
    public RandomTeleportCommand(MunchySMP plugin) { this.plugin = plugin; Bukkit.getPluginManager().registerEvents(this, plugin); }

    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) { sender.sendMessage(plugin.message("&cPlayers only.")); return true; }
        if (args.length == 0) { teleport(player, "overworld"); return true; }
        if (args[0].equalsIgnoreCase("menu")) { openMenu(player); return true; }
        teleport(player, args[0].toLowerCase(Locale.ROOT)); return true;
    }
    private void openMenu(Player player) {
        Inventory menu = Bukkit.createInventory(null, 27, MENU_TITLE);
        menu.setItem(11, button(Material.GRASS_BLOCK, "§a§lOverworld"));
        menu.setItem(13, button(Material.NETHERRACK, "§c§lNether"));
        menu.setItem(15, button(Material.END_STONE, "§e§lThe End"));
        player.openInventory(menu);
    }
    private ItemStack button(Material material, String name) {
        ItemStack item = new ItemStack(material); ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name); meta.setLore(List.of("§7Random safe teleport", "§eClick to select")); item.setItemMeta(meta); return item;
    }
    @EventHandler public void onMenuClick(InventoryClickEvent event) {
        if (!MENU_TITLE.equals(event.getView().getTitle())) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player) || event.getRawSlot() < 0 || event.getRawSlot() >= 27) return;
        switch (event.getRawSlot()) {
            case 11 -> { player.closeInventory(); teleport(player, "overworld"); }
            case 13 -> { player.closeInventory(); teleport(player, "nether"); }
            case 15 -> { player.closeInventory(); teleport(player, "end"); }
            default -> { }
        }
    }
    private void teleport(Player player, String destination) {
        World.Environment environment = switch (destination) {
            case "overworld", "world" -> World.Environment.NORMAL;
            case "nether" -> World.Environment.NETHER;
            case "end", "the_end" -> World.Environment.THE_END;
            default -> null;
        };
        if (environment == null) { player.sendMessage(plugin.message("&eUsage: /rtp <overworld|nether|end>")); return; }
        // Overworld RTP always targets the dedicated Survival world, regardless of
        // whether the player started in Spawn, AFK, FFA, or another world.
        World world = environment == World.Environment.NORMAL
                ? plugin.worlds().survivalWorld()
                : Bukkit.getWorlds().stream().filter(w -> w.getEnvironment() == environment).findFirst().orElse(null);
        if (world == null) { player.sendMessage(plugin.message("&cThat dimension is not loaded on this server.")); return; }
        int radius = switch (environment) {
            case NORMAL -> Math.max(100, plugin.getConfig().getInt("rtp.overworld-radius", 50000));
            case NETHER -> Math.max(100, plugin.getConfig().getInt("rtp.nether-radius", 20000));
            case THE_END -> Math.max(100, plugin.getConfig().getInt("rtp.end-radius", 20000));
            default -> 50000;
        };
        int attempts = Math.max(5, plugin.getConfig().getInt("rtp.attempts", 30));
        for (int i = 0; i < attempts; i++) {
            int x = ThreadLocalRandom.current().nextInt(-radius, radius + 1);
            int z = ThreadLocalRandom.current().nextInt(-radius, radius + 1);
            int y = environment == World.Environment.NETHER
                    ? findNetherLandingY(world, x, z)
                    : world.getHighestBlockYAt(x, z);
            if (y == Integer.MIN_VALUE) continue;
            Location landing = new Location(world, x + .5, y + 1.0, z + .5);
            player.sendMessage(plugin.message("&aFinding a safe random location in the " + destination + "..."));
            player.teleportAsync(landing).thenAccept(ok -> { if (!ok && player.isOnline()) player.sendMessage(plugin.message("&cTeleport failed. Try again.")); });
            return;
        }
        player.sendMessage(plugin.message("&cCouldn't find a safe location. Try again."));
    }

    /**
     * Finds a safe Nether floor below the roof. The vanilla height map can return
     * the bedrock ceiling, so Nether RTP deliberately scans the real terrain band.
     */
    private int findNetherLandingY(World world, int x, int z) {
        int minY = Math.max(world.getMinHeight() + 5, 32);
        int maxY = Math.min(world.getMaxHeight() - 10, 118);
        if (maxY <= minY) return Integer.MIN_VALUE;
        int startY = ThreadLocalRandom.current().nextInt(Math.max(minY + 1, 70), maxY + 1);
        for (int y = startY; y >= minY; y--) {
            Material ground = world.getBlockAt(x, y, z).getType();
            if (!ground.isSolid() || ground == Material.BEDROCK || ground == Material.LAVA
                    || ground == Material.MAGMA_BLOCK || ground == Material.CACTUS
                    || ground == Material.FIRE || ground == Material.SOUL_FIRE) continue;
            if (!world.getBlockAt(x, y + 1, z).isPassable()
                    || !world.getBlockAt(x, y + 2, z).isPassable()) continue;
            return y;
        }
        return Integer.MIN_VALUE;
    }
}