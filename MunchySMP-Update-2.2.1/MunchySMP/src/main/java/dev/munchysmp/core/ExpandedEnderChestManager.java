package dev.munchysmp.core;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.*;

public final class ExpandedEnderChestManager implements Listener {
    private static final String TITLE = "§5§lEnder Chest";
    private final JavaPlugin plugin;
    private final File file;
    private final Map<UUID, Inventory> openInventories = new HashMap<>();
    private final Map<UUID, UUID> viewers = new HashMap<>();

    private static final class ChestHolder implements InventoryHolder {
        private final UUID owner;
        private Inventory inventory;
        ChestHolder(UUID owner) { this.owner = owner; }
        UUID owner() { return owner; }
        @Override public Inventory getInventory() { return inventory; }
    }

    public ExpandedEnderChestManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "expanded-enderchests.yml");
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, this::saveAll, 100L, 100L);
    }

    public void open(Player viewer, UUID owner) {
        UUID currentViewer = viewers.get(owner);
        if (currentViewer != null && !currentViewer.equals(viewer.getUniqueId())) {
            viewer.sendMessage("§cThat expanded Ender Chest is currently being viewed by someone else.");
            return;
        }
        Inventory inv = Bukkit.createInventory(new ChestHolder(owner), 54, TITLE);
        ChestHolder holder = (ChestHolder) inv.getHolder();
        holder.inventory = inv;
        YamlConfiguration data = YamlConfiguration.loadConfiguration(file);
        List<?> stored = data.getList(owner.toString());
        if (stored != null) {
            ItemStack[] contents = new ItemStack[54];
            for (int slot = 0; slot < Math.min(54, stored.size()); slot++) {
                Object value = stored.get(slot);
                if (value instanceof ItemStack item) contents[slot] = item;
            }
            inv.setContents(contents);
        }
        openInventories.put(owner, inv);
        viewers.put(owner, viewer.getUniqueId());
        viewer.openInventory(inv);
    }

    @EventHandler
    public void close(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof ChestHolder holder)) return;
        UUID owner = holder.owner();
        save(holder.owner(), event.getInventory());
        openInventories.remove(owner);
        viewers.remove(owner);
    }

    @EventHandler
    public void quit(PlayerQuitEvent event) {
        event.getPlayer().closeInventory();
    }

    private void saveAll() {
        for (Map.Entry<UUID, Inventory> entry : openInventories.entrySet()) save(entry.getKey(), entry.getValue());
    }

    private void save(UUID owner, Inventory inventory) {
        YamlConfiguration data = YamlConfiguration.loadConfiguration(file);
        data.set(owner.toString(), Arrays.asList(inventory.getContents()));
        try {
            plugin.getDataFolder().mkdirs();
            data.save(file);
        } catch (IOException ex) {
            plugin.getLogger().severe("Could not save expanded Ender Chests: " + ex.getMessage());
        }
    }
}
