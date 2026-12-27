package dev.munchysmp.core;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.ShulkerBox;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;

public final class WorthCommand implements CommandExecutor, TabCompleter, Listener {
    private static final String TITLE = "§5§lItem Worth";
    private static final String WORTH_LORE_MARKER = "Sell worth:";
    private final MunchySMP plugin;
    private final Map<UUID,Integer> pages = new HashMap<>();
    private final List<Material> priced = new ArrayList<>();

    public WorthCommand(MunchySMP plugin) {
        this.plugin=plugin;
        refresh();
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Player player : Bukkit.getOnlinePlayers()) updateInventoryTooltips(player);
        }, 1L, 20L);
    }

    private void refresh() {
        priced.clear();
        for (Material m: Material.values()) if (!m.isAir() && m.isItem() && plugin.worth(m)>=0) priced.add(m);
        priced.sort((left, right) -> {
            int byPrice = Double.compare(plugin.worth(right), plugin.worth(left));
            return byPrice != 0 ? byPrice : left.name().compareTo(right.name());
        });
    }

    private ItemStack button(Material type,String name,String... lore) {
        ItemStack i=new ItemStack(type);
        ItemMeta meta=i.getItemMeta();
        meta.setDisplayName(MunchySMP.color(name));
        meta.setLore(Arrays.stream(lore).map(MunchySMP::color).toList());
        i.setItemMeta(meta);
        return i;
    }

    private void open(Player p,int page) {
        refresh();
        int max=Math.max(0,(priced.size()-1)/45);
        page=Math.max(0,Math.min(page,max));
        pages.put(p.getUniqueId(),page);
        Inventory inv=Bukkit.createInventory(null,54,TITLE);
        int start=page*45;
        for(int slot=0;slot<45 && start+slot<priced.size();slot++) {
            Material m=priced.get(start+slot);
            ItemStack i=new ItemStack(m);
            ItemMeta meta=i.getItemMeta();
            meta.setLore(List.of("§aSell price: "+plugin.money(plugin.worth(m))+" each","§8Click for price details"));
            i.setItemMeta(meta);
            inv.setItem(slot,i);
        }
        inv.setItem(45,button(Material.ARROW,"&dPrevious page","&7Page "+Math.max(1,page)+" of "+(max+1)));
        inv.setItem(49,button(Material.BOOK,"&5&lItem Worth","&7Sorted: highest price to lowest","&7Total priced materials: "+priced.size()));
        inv.setItem(53,button(Material.ARROW,"&dNext page","&7Page "+(page+1)+" of "+(max+1)));
        p.openInventory(inv);
    }

    private void updateInventoryTooltips(Player player) {
        for (int slot = 0; slot < player.getInventory().getSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (stack == null || stack.getType().isAir()) continue;
            ItemMeta meta = stack.getItemMeta();
            List<String> lore = new ArrayList<>(meta.hasLore() ? meta.getLore() : List.of());
            boolean changed = lore.removeIf(line -> org.bukkit.ChatColor.stripColor(line).startsWith(WORTH_LORE_MARKER));
            double each = worthIncludingContents(stack, 0);
            if (each >= 0) {
                lore.add("§8Sell worth: §a" + plugin.money(each) + " each");
                changed = true;
            }
            if (changed) {
                meta.setLore(lore.isEmpty() ? null : lore);
                stack.setItemMeta(meta);
            }
        }
    }

    private double worthIncludingContents(ItemStack stack, int depth) {
        if (stack == null || stack.getType().isAir() || depth > 4) return 0;
        double baseWorth = plugin.worth(stack.getType());
        if (baseWorth < 0) return -1;
        double total = baseWorth;
        if (stack.getItemMeta() instanceof BlockStateMeta blockMeta
                && blockMeta.getBlockState() instanceof ShulkerBox shulker) {
            for (ItemStack inside : shulker.getInventory().getContents()) {
                if (inside != null && !inside.getType().isAir()) {
                    double insideWorth = worthIncludingContents(inside, depth + 1);
                    if (insideWorth > 0) total += insideWorth * inside.getAmount();
                }
            }
        }
        return total;
    }

    @EventHandler
    public void click(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p) || !TITLE.equals(e.getView().getTitle())) return;
        e.setCancelled(true);
        int slot=e.getRawSlot();
        if(slot<0 || slot>=54)return;
        int page=pages.getOrDefault(p.getUniqueId(),0);
        if(slot==45){open(p,page-1);return;}
        if(slot==53){open(p,page+1);return;}
        ItemStack i=e.getCurrentItem();
        if(i==null||i.getType().isAir()||!i.getType().isItem())return;
        double value=plugin.worth(i.getType());
        if(value>=0)p.sendMessage(plugin.message("&e"+pretty(i.getType())+" &7is worth &a"+plugin.money(value)+" &7per item."));
    }

    @Override public boolean onCommand(CommandSender sender,Command command,String label,String[] args) {
        if(!sender.hasPermission("munchysmp.worth")){sender.sendMessage(plugin.message("&cYou don't have permission."));return true;}
        if(!(sender instanceof Player p)){sender.sendMessage(plugin.message("&cPlayers only."));return true;}
        if(args.length==0){open(p,0);return true;}
        if(args[0].equalsIgnoreCase("hand")){
            ItemStack hand=p.getInventory().getItemInMainHand();
            if(hand.getType().isAir()){p.sendMessage(plugin.message("&cYour hand is empty."));return true;}
            show(p,hand.getType(),hand.getAmount());return true;
        }
        if(args[0].equalsIgnoreCase("inventory")||args[0].equalsIgnoreCase("inv")){
            double total=0;
            for(ItemStack i:p.getInventory().getStorageContents())
                if(i!=null&&!i.getType().isAir()) { double itemWorth=worthIncludingContents(i,0); if(itemWorth>0) total+=itemWorth*i.getAmount(); }
            p.sendMessage(plugin.message("&eYour inventory is worth &a"+plugin.money(total)));
            return true;
        }
        Material m=Material.matchMaterial(String.join("_",args));
        if(m==null||m.isAir()){p.sendMessage(plugin.message("&cUnknown item."));return true;}
        show(p,m,1);return true;
    }

    private void show(Player p,Material m,int amount) {
        double v=plugin.worth(m);
        if(v<0)p.sendMessage(plugin.message("&cNo sell price is configured for that item."));
        else p.sendMessage(plugin.message("&e"+pretty(m)+" x"+amount+" = &a"+plugin.money(v*amount)+" &7("+plugin.money(v)+" each)"));
    }

    static String pretty(Material m) {
        StringBuilder b=new StringBuilder();
        for(String w:m.name().toLowerCase(Locale.ROOT).split("_")) {
            if(b.length()>0)b.append(' ');
            b.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return b.toString();
    }

    @Override public List<String> onTabComplete(CommandSender s,Command c,String a,String[] args) {
        return args.length==1?List.of("hand","inventory","bamboo","kelp"):Collections.emptyList();
    }
}
