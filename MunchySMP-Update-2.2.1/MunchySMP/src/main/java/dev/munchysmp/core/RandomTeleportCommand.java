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
        if (args.length == 0) { openMenu(player); return true; }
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
        World currentWorld = player.getWorld();
        World world = environment == currentWorld.getEnvironment()
                ? currentWorld
                : Bukkit.getWorlds().stream().filter(w -> w.getEnvironment() == environment).findFirst().orElse(null);
        if (world == null) { player.sendMessage(plugin.message("&cThat dimension is not loaded on this server.")); return; }

        // In the dedicated FFA world, keep random teleports inside the arena boundaries.
        if (environment == World.Environment.NORMAL && world.equals(plugin.worlds().ffaWorld())) {
            Location arenaLanding = plugin.ffa().randomTeleportLocation();
            if (arenaLanding == null) {
                player.sendMessage(plugin.message("&cThe FFA arena is not ready for random teleport."));
                return;
            }
            player.sendMessage(plugin.message("&aFinding a safe random location inside the FFA arena..."));
            player.teleportAsync(arenaLanding).thenAccept(ok -> {
                if (!ok && player.isOnline()) player.sendMessage(plugin.message("&cTeleport failed. Try again."));
            });
            return;
        }
        int radius = switch (environment) {
            case NORMAL -> Math.max(100, plugin.getConfig().getInt("rtp.overworld-radius", 50000));
            case NETHER -> Math.max(100, plugin.getConfig().getInt("rtp.nether-radius", 20000));
            case THE_END -> Math.max(100, plugin.getConfig().getInt("rtp.end-radius", 20000));
            default -> 50000;
        };
        int attempts = Math.max(5, plugin.getConfig().getInt("rtp.attempts", 30));
        for (int i = 0; i < attempts; i++) {
            int x = ThreadLocalRandom.current().nextInt(-radius, radius + 1), z = ThreadLocalRandom.current().nextInt(-radius, radius + 1);
            int y = world.getHighestBlockYAt(x, z); Location landing = new Location(world, x + .5, y + 1.0, z + .5);
            Material ground = world.getBlockAt(x, y, z).getType();
            if (!ground.isSolid() || ground == Material.LAVA || ground == Material.MAGMA_BLOCK || ground == Material.CACTUS || ground == Material.FIRE || ground == Material.SOUL_FIRE) continue;
            if (!world.getBlockAt(x, y + 1, z).isPassable() || !world.getBlockAt(x, y + 2, z).isPassable()) continue;
            player.sendMessage(plugin.message("&aFinding a safe random location in the " + destination + "..."));
            player.teleportAsync(landing).thenAccept(ok -> { if (!ok && player.isOnline()) player.sendMessage(plugin.message("&cTeleport failed. Try again.")); });
            return;
        }
        player.sendMessage(plugin.message("&cCouldn't find a safe location. Try again."));
    }
}