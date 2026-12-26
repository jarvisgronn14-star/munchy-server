package dev.munchysmp.core;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;

/** Deposit items, review the total, then explicitly confirm a sale. */
public final class SellCommand implements org.bukkit.command.CommandExecutor, Listener {
    private final MunchySMP plugin;
    private final Map<UUID, Inventory> sessions = new HashMap<>();
    private final Set<UUID> transitioning = new HashSet<>();

    public SellCommand(MunchySMP plugin) { this.plugin = plugin; }

    private ItemStack button(Material type, String name, String... lore) {
        ItemStack item = new ItemStack(type);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(MunchySMP.color(name));
        meta.setLore(Arrays.stream(lore).map(MunchySMP::color).toList());
        item.setItemMeta(meta);
        return item;
    }

    private Inventory newDeposit(Player player) {
        Inventory inv = Bukkit.createInventory(new SellHolder(false), 54, "§5§lSell - Deposit Items");
        inv.setItem(45, button(Material.BARRIER, "&cClose", "&7Your items will be returned."));
        inv.setItem(49, button(Material.EMERALD, "&a&lReview Sale", "&7Check the total before selling."));
        inv.setItem(53, button(Material.PAPER, "&dHow to Sell", "&7Place items in the top slots.", "&7Then click Review Sale."));
        sessions.put(player.getUniqueId(), inv);
        return inv;
    }

    private void openDeposit(Player player) {
        Inventory inv = sessions.computeIfAbsent(player.getUniqueId(), id -> newDeposit(player));
        if (!(inv.getHolder() instanceof SellHolder)) inv = newDeposit(player);
        player.openInventory(inv);
    }

    private double total(Inventory inv) {
        double value = 0;
        for (int i = 0; i < 45; i++) {
            ItemStack item = inv.getItem(i);
            if (item != null && !item.getType().isAir()) {
                double worth = plugin.worth(item.getType());
                if (worth >= 0) value += worth * item.getAmount();
            }
        }
        return value;
    }

    private int countPriced(Inventory inv) {
        int count = 0;
        for (int i = 0; i < 45; i++) {
            ItemStack item = inv.getItem(i);
            if (item != null && !item.getType().isAir() && plugin.worth(item.getType()) >= 0) count += item.getAmount();
        }
        return count;
    }

    private void openConfirm(Player player) {
        Inventory deposit = sessions.get(player.getUniqueId());
        if (deposit == null) return;
        double value = total(deposit);
        int count = countPriced(deposit);
        Inventory confirm = Bukkit.createInventory(new SellHolder(true), 27, "§5§lConfirm Your Sale");
        confirm.setItem(11, button(Material.LIME_CONCRETE, "&a&lCONFIRM SALE", "&7Sell " + count + " priced items."));
        confirm.setItem(13, button(Material.GOLD_INGOT, "&eSale Total: &a" + plugin.money(value), "&7Only items with a sell price are sold."));
        confirm.setItem(15, button(Material.RED_CONCRETE, "&c&lCANCEL", "&7Return to your deposit."));
        transitioning.add(player.getUniqueId());
        player.openInventory(confirm);
        transitioning.remove(player.getUniqueId());
    }

    private void completeSale(Player player) {
        Inventory deposit = sessions.remove(player.getUniqueId());
        if (deposit == null) return;
        double value = 0;
        int count = 0;
        for (int i = 0; i < 45; i++) {
            ItemStack item = deposit.getItem(i);
            if (item == null || item.getType().isAir()) continue;
            double worth = plugin.worth(item.getType());
            if (worth < 0) continue;
            value += worth * item.getAmount();
            count += item.getAmount();
            deposit.setItem(i, null);
        }
        // Return anything without a configured sell value rather than deleting it.
        returnContents(player, deposit);
        if (count > 0) {
            plugin.economy().deposit(player, value);
            player.sendMessage(plugin.message("&aSold " + count + " items for &e" + plugin.money(value) + "&a."));
        } else player.sendMessage(plugin.message("&cThere were no sellable items in that deposit."));
        player.closeInventory();
    }

    private void returnContents(Player player, Inventory inv) {
        for (int i = 0; i < 45; i++) {
            ItemStack item = inv.getItem(i);
            if (item == null || item.getType().isAir()) continue;
            Map<Integer, ItemStack> overflow = player.getInventory().addItem(item.clone());
            overflow.values().forEach(left -> player.getWorld().dropItemNaturally(player.getLocation(), left));
            inv.setItem(i, null);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void click(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || !(event.getView().getTopInventory().getHolder() instanceof SellHolder holder)) return;
        int raw = event.getRawSlot();
        if (holder.confirm) {
            event.setCancelled(true);
            if (raw == 11) completeSale(player);
            else if (raw == 15) openDeposit(player);
            return;
        }
        if (raw >= 0 && raw < 54) {
            if (raw >= 45) {
                event.setCancelled(true);
                if (raw == 45) player.closeInventory();
                if (raw == 49) openConfirm(player);
            }
        } else if (event.isShiftClick()) {
            // Shift-clicking from the player's inventory deposits the whole stack
            // into the sell GUI, like a normal chest quick-move action.
            event.setCancelled(true);
            ItemStack clicked = event.getCurrentItem();
            if (clicked == null || clicked.getType().isAir()) return;
            ItemStack moving = clicked.clone();
            Inventory deposit = event.getView().getTopInventory();
            int remaining = moving.getAmount();
            // First top up matching stacks, then use empty deposit slots (0-44).
            for (int i = 0; i < 45 && remaining > 0; i++) {
                ItemStack existing = deposit.getItem(i);
                if (existing == null || existing.getType().isAir() || !existing.isSimilar(moving)) continue;
                int room = existing.getMaxStackSize() - existing.getAmount();
                if (room <= 0) continue;
                int moved = Math.min(room, remaining);
                existing.setAmount(existing.getAmount() + moved);
                remaining -= moved;
            }
            for (int i = 0; i < 45 && remaining > 0; i++) {
                ItemStack existing = deposit.getItem(i);
                if (existing != null && !existing.getType().isAir()) continue;
                int moved = Math.min(moving.getMaxStackSize(), remaining);
                ItemStack placed = moving.clone();
                placed.setAmount(moved);
                deposit.setItem(i, placed);
                remaining -= moved;
            }
            if (remaining <= 0) event.setCurrentItem(null);
            else {
                ItemStack leftover = moving.clone();
                leftover.setAmount(remaining);
                event.setCurrentItem(leftover);
            }
            player.updateInventory();
        }
    }

    @EventHandler public void drag(InventoryDragEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof SellHolder holder)) return;
        if (holder.confirm || event.getRawSlots().stream().anyMatch(slot -> slot >= 45)) event.setCancelled(true);
    }

    @EventHandler public void close(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player) || !(event.getInventory().getHolder() instanceof SellHolder holder) || holder.confirm) return;
        if (transitioning.contains(player.getUniqueId())) return;
        Inventory session = sessions.remove(player.getUniqueId());
        if (session != null) returnContents(player, session);
    }

    @EventHandler public void quit(PlayerQuitEvent event) {
        Inventory session = sessions.remove(event.getPlayer().getUniqueId());
        if (session != null) {
            for (int i = 0; i < 45; i++) {
                ItemStack item = session.getItem(i);
                if (item != null && !item.getType().isAir()) event.getPlayer().getWorld().dropItemNaturally(event.getPlayer().getLocation(), item);
            }
        }
    }

    @Override public boolean onCommand(org.bukkit.command.CommandSender sender, org.bukkit.command.Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) { sender.sendMessage(plugin.message("&cPlayers only.")); return true; }
        if (!player.hasPermission("munchysmp.sell")) { player.sendMessage(plugin.message("&cYou don't have permission.")); return true; }
        openDeposit(player);
        return true;
    }

    private static final class SellHolder implements InventoryHolder {
        private final boolean confirm;
        private SellHolder(boolean confirm) { this.confirm = confirm; }
        @Override public Inventory getInventory() { return null; }
    }
}
