package dev.munchysmp.core;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.ShulkerBox;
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
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;

public final class SellCommand implements org.bukkit.command.CommandExecutor, Listener {
    private final MunchySMP plugin;
    private final Map<UUID, Inventory> sessions = new java.util.concurrent.ConcurrentHashMap<>();
    private final Set<UUID> transitioning = new HashSet<>();
    private final SellMultiplierManager multipliers;

    public SellCommand(MunchySMP plugin, SellMultiplierManager multipliers) {
        this.plugin = plugin;
        this.multipliers = multipliers;
    }

    private ItemStack button(Material type, String name, String... lore) {
        ItemStack item = new ItemStack(type);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(MunchySMP.color(name));
        meta.setLore(Arrays.stream(lore).map(MunchySMP::color).toList());
        item.setItemMeta(meta);
        return item;
    }

    private Inventory newDeposit(Player player) {
        SellHolder holder = new SellHolder(false);
        Inventory inv = Bukkit.createInventory(holder, 54, "§5§lSell - Deposit Items");
        holder.inventory = inv;
        inv.setItem(45, button(Material.LIME_STAINED_GLASS_PANE, "&a&lSell & Close", "&7Close the menu to sell your items."));
        inv.setItem(49, button(Material.EMERALD, "&a&lReview Sale", "&7Check the total before selling."));
        return inv;
    }

    private void openDeposit(Player player) {
        Inventory inv = sessions.get(player.getUniqueId());
        if (inv == null || !(inv.getHolder() instanceof SellHolder holder) || holder.confirm) {
            inv = newDeposit(player);
            sessions.put(player.getUniqueId(), inv);
        }
        player.openInventory(inv);
    }

    private double stackValue(Player player, ItemStack stack, int depth) {
        if (stack == null || stack.getType().isAir() || depth > 4) return 0;
        double base = plugin.worth(stack.getType());
        double total = base >= 0 ? multipliers.sellValue(player, stack.getType(), stack.getAmount(), base) : 0;
        if (stack.getItemMeta() instanceof BlockStateMeta blockMeta
                && blockMeta.getBlockState() instanceof ShulkerBox shulker) {
            for (ItemStack inside : shulker.getInventory().getContents()) {
                if (inside != null && !inside.getType().isAir()) total += stackValue(player, inside, depth + 1);
            }
        }
        return total;
    }

    private int stackItemCount(ItemStack stack, int depth) {
        if (stack == null || stack.getType().isAir() || depth > 4) return 0;
        int count = stack.getAmount();
        if (stack.getItemMeta() instanceof BlockStateMeta blockMeta
                && blockMeta.getBlockState() instanceof ShulkerBox shulker) {
            for (ItemStack inside : shulker.getInventory().getContents()) {
                if (inside != null && !inside.getType().isAir()) count += stackItemCount(inside, depth + 1);
            }
        }
        return count;
    }

    private void recordStack(Player player, ItemStack stack, int depth) {
        if (stack == null || stack.getType().isAir() || depth > 4) return;
        double worth = plugin.worth(stack.getType());
        if (worth >= 0) multipliers.record(player, stack.getType(), stack.getAmount(), worth);
        if (stack.getItemMeta() instanceof BlockStateMeta blockMeta
                && blockMeta.getBlockState() instanceof ShulkerBox shulker) {
            for (ItemStack inside : shulker.getInventory().getContents()) {
                if (inside != null && !inside.getType().isAir()) recordStack(player, inside, depth + 1);
            }
        }
    }

    private double total(Player player, Inventory inv) {
        double value = 0;
        for (int i = 0; i < 45; i++) value += stackValue(player, inv.getItem(i), 0);
        return value;
    }

    private int countPriced(Inventory inv) {
        int count = 0;
        for (int i = 0; i < 45; i++) count += stackItemCount(inv.getItem(i), 0);
        return count;
    }

    private void openConfirm(Player player) {
        Inventory deposit = sessions.get(player.getUniqueId());
        if (deposit == null) return;
        double value = total(player, deposit);
        int count = countPriced(deposit);
        SellHolder holder = new SellHolder(true);
        Inventory confirm = Bukkit.createInventory(holder, 27, "§5§lConfirm Your Sale");
        holder.inventory = confirm;
        confirm.setItem(11, button(Material.LIME_STAINED_GLASS_PANE, "&a&lYES - CONFIRM SALE", "&7Sell " + count + " priced items."));
        confirm.setItem(13, button(Material.GOLD_INGOT, "&eSale Total: &a" + plugin.money(value), "&7Shulker contents are included."));
        confirm.setItem(15, button(Material.RED_STAINED_GLASS_PANE, "&c&lNO - CANCEL", "&7Return to your deposit."));
        transitioning.add(player.getUniqueId());
        try {
            player.openInventory(confirm);
        } finally {
            transitioning.remove(player.getUniqueId());
        }
    }

    private void completeSale(Player player) {
        Inventory deposit = sessions.remove(player.getUniqueId());
        if (deposit == null) return;
        double value = total(player, deposit);
        int count = countPriced(deposit);
        for (int i = 0; i < 45; i++) {
            ItemStack item = deposit.getItem(i);
            if (item == null || item.getType().isAir()) continue;
            recordStack(player, item, 0);
            deposit.setItem(i, null);
        }
        returnContents(player, deposit);
        if (count > 0) {
            plugin.economy().deposit(player, value);
            player.sendMessage(plugin.message("&aSold " + count + " items (including shulker contents) for &e" + plugin.money(value) + "&a."));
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
                if (raw == 45) completeSale(player);
                if (raw == 49) openConfirm(player);
            } else if (event.isShiftClick()) event.setCancelled(true);
        } else if (event.isShiftClick()) {
            event.setCancelled(true);
            Inventory deposit = sessions.get(player.getUniqueId());
            ItemStack source = event.getCurrentItem();
            if (deposit == null || source == null || source.getType().isAir()) return;
            ItemStack moving = source.clone();
            int remaining = moving.getAmount();
            for (int slot = 0; slot < 45 && remaining > 0; slot++) {
                ItemStack existing = deposit.getItem(slot);
                if (existing == null || existing.getType().isAir() || !existing.isSimilar(moving)) continue;
                int space = existing.getMaxStackSize() - existing.getAmount();
                int put = Math.min(space, remaining);
                if (put > 0) { existing.setAmount(existing.getAmount() + put); remaining -= put; }
            }
            for (int slot = 0; slot < 45 && remaining > 0; slot++) {
                ItemStack existing = deposit.getItem(slot);
                if (existing != null && !existing.getType().isAir()) continue;
                int put = Math.min(moving.getMaxStackSize(), remaining);
                ItemStack placed = moving.clone(); placed.setAmount(put); deposit.setItem(slot, placed); remaining -= put;
            }
            if (remaining < moving.getAmount()) {
                if (remaining == 0) event.setCurrentItem(null);
                else { source.setAmount(remaining); event.setCurrentItem(source); }
            }
        }
    }

    @EventHandler public void drag(InventoryDragEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof SellHolder holder)) return;
        if (holder.confirm || event.getRawSlots().stream().anyMatch(slot -> slot >= 45)) event.setCancelled(true);
    }

    @EventHandler public void close(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player) || !(event.getInventory().getHolder() instanceof SellHolder holder) || holder.confirm) return;
        if (transitioning.contains(player.getUniqueId())) return;
        if (sessions.containsKey(player.getUniqueId())) completeSale(player);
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
        private Inventory inventory;
        private SellHolder(boolean confirm) { this.confirm = confirm; }
        @Override public Inventory getInventory() { return inventory; }
    }
}
