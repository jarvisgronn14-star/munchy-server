package dev.munchysmp.core;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.List;

public final class SettingsCommand implements CommandExecutor, Listener {
    private static final String TITLE = "§5§lMunchySMP Settings";
    private final MunchySMP plugin;

    public SettingsCommand(MunchySMP plugin) {
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    private ItemStack button(Material material, String name, boolean enabled, String description) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName((enabled ? "§a" : "§c") + name + (enabled ? " §aON" : " §cOFF"));
        meta.setLore(List.of("§7" + description, "§eClick to toggle"));
        item.setItemMeta(meta);
        return item;
    }

    private void open(Player player) {
        Inventory inv = Bukkit.createInventory(null, 27, TITLE);
        inv.setItem(11, button(Material.PAPER, "Server Chat", plugin.getConfig().getBoolean("settings.chat-enabled", true), "Enable or disable public chat."));
        inv.setItem(15, button(Material.ZOMBIE_SPAWN_EGG, "Natural Mob Spawning", plugin.getConfig().getBoolean("settings.mob-spawning", true), "Toggle natural mob spawning."));
        player.openInventory(inv);
    }

    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) { sender.sendMessage(plugin.message("&cPlayers only.")); return true; }
        if (!player.hasPermission("munchysmp.admin") && !player.hasPermission("munchysmp.owner") && !player.hasPermission("munchysmp.dev")) { player.sendMessage(plugin.message("&cOnly staff can change server settings.")); return true; }
        open(player);
        return true;
    }

    @EventHandler public void onClick(InventoryClickEvent event) {
        if (!TITLE.equals(event.getView().getTitle())) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player) || event.getClickedInventory() != event.getView().getTopInventory()) return;
        if (!player.hasPermission("munchysmp.admin") && !player.hasPermission("munchysmp.owner") && !player.hasPermission("munchysmp.dev")) { player.closeInventory(); return; }
        if (event.getRawSlot() == 11) {
            boolean enabled = !plugin.getConfig().getBoolean("settings.chat-enabled", true);
            plugin.getConfig().set("settings.chat-enabled", enabled);
            plugin.saveConfig();
            player.sendMessage(plugin.message("&aPublic chat " + (enabled ? "enabled." : "disabled.")));
            open(player);
        } else if (event.getRawSlot() == 15) {
            boolean enabled = !plugin.getConfig().getBoolean("settings.mob-spawning", true);
            plugin.getConfig().set("settings.mob-spawning", enabled);
            plugin.saveConfig();
            player.sendMessage(plugin.message("&aNatural mob spawning " + (enabled ? "enabled." : "disabled.")));
            open(player);
        }
    }

    @EventHandler public void onChat(AsyncPlayerChatEvent event) {
        if (!plugin.getConfig().getBoolean("settings.chat-enabled", true)) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(plugin.message("&cPublic chat is currently disabled."));
        }
    }

    @EventHandler public void onNaturalSpawn(CreatureSpawnEvent event) {
        if (!plugin.getConfig().getBoolean("settings.mob-spawning", true)
                && (event.getSpawnReason() == CreatureSpawnEvent.SpawnReason.NATURAL
                || event.getSpawnReason() == CreatureSpawnEvent.SpawnReason.CHUNK_GEN)) event.setCancelled(true);
    }
}
