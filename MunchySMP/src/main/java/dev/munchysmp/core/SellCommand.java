package dev.munchysmp.core;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import java.util.*;

public final class SellCommand implements CommandExecutor, Listener {
    private static final String TITLE="§5§lSell Items";
    private final MunchySMP plugin;
    private final Map<UUID,Map<Integer,Integer>> slotMap=new HashMap<>();
    public SellCommand(MunchySMP plugin){this.plugin=plugin;}
    private ItemStack button(Material m,String name,String... lore){ItemStack i=new ItemStack(m);ItemMeta meta=i.getItemMeta();meta.setDisplayName(MunchySMP.color(name));meta.setLore(Arrays.stream(lore).map(MunchySMP::color).toList());i.setItemMeta(meta);return i;}
    private void open(Player p){Inventory inv=Bukkit.createInventory(null,54,TITLE);ItemStack[] contents=p.getInventory().getStorageContents();int slot=0;double total=0;int count=0;Map<Integer,Integer> mapping=new HashMap<>();
        for(int source=0;source<contents.length;source++){ItemStack stack=contents[source];if(stack==null||stack.getType().isAir()||plugin.worth(stack.getType())<0)continue;if(slot>=45)break;mapping.put(slot,source);ItemStack display=stack.clone();ItemMeta meta=display.getItemMeta();List<String> lore=meta.hasLore()?new ArrayList<>(meta.getLore()):new ArrayList<>();lore.add("§aWorth: "+plugin.money(plugin.worth(stack.getType())*stack.getAmount()));lore.add("§eClick to sell this stack");meta.setLore(lore);display.setItemMeta(meta);inv.setItem(slot++,display);total+=plugin.worth(stack.getType())*stack.getAmount();count+=stack.getAmount();}
        inv.setItem(49,button(Material.EMERALD,"&a&lSell All Priced Items","&7Items: "+count,"&7Total: &a"+plugin.money(total),"&eClick to sell everything shown"));
        inv.setItem(45,button(Material.BARRIER,"&cClose"));inv.setItem(53,button(Material.PAPER,"&dSell Menu","&7Click an item to sell its stack."));slotMap.put(p.getUniqueId(),mapping);p.openInventory(inv);}
    @EventHandler public void click(InventoryClickEvent e){if(!(e.getWhoClicked() instanceof Player p)||!TITLE.equals(e.getView().getTitle()))return;e.setCancelled(true);int slot=e.getRawSlot();if(slot<0||slot>=54)return;if(slot==45){p.closeInventory();return;}if(slot==49){sellAll(p);open(p);return;}if(slot>=45)return;ItemStack shown=e.getCurrentItem();if(shown==null||shown.getType().isAir())return;
        // Match the displayed stack against the player's current storage inventory before removing it.
        Integer source=slotMap.getOrDefault(p.getUniqueId(),Collections.emptyMap()).get(slot);if(source==null)return;ItemStack actual=p.getInventory().getItem(source);if(actual!=null&&actual.getType()==shown.getType()&&actual.getAmount()==shown.getAmount()&&plugin.worth(actual.getType())>=0){int amount=actual.getAmount();double value=plugin.worth(actual.getType())*amount;Material type=actual.getType();p.getInventory().setItem(source,null);plugin.economy().deposit(p,value);p.sendMessage(plugin.message("&aSold "+amount+"x "+WorthCommand.pretty(type)+" for &e"+plugin.money(value)+"&a."));open(p);}
    }
    private void sellAll(Player p){double total=0;int count=0;ItemStack[] items=p.getInventory().getStorageContents();for(int i=0;i<items.length;i++){ItemStack stack=items[i];if(stack==null||stack.getType().isAir())continue;double worth=plugin.worth(stack.getType());if(worth<0)continue;total+=worth*stack.getAmount();count+=stack.getAmount();items[i]=null;}p.getInventory().setStorageContents(items);if(count>0){plugin.economy().deposit(p,total);p.sendMessage(plugin.message("&aSold "+count+" items for &e"+plugin.money(total)+"&a."));}else p.sendMessage(plugin.message("&cYou have no priced items to sell."));}
    @Override public boolean onCommand(CommandSender sender,Command command,String label,String[] args){if(!(sender instanceof Player p)){sender.sendMessage(plugin.message("&cPlayers only."));return true;}if(!p.hasPermission("munchysmp.sell")){p.sendMessage(plugin.message("&cYou don't have permission."));return true;}if(args.length==0){open(p);return true;}if(args[0].equalsIgnoreCase("all")){sellAll(p);return true;}if(args[0].equalsIgnoreCase("hand")){ItemStack hand=p.getInventory().getItemInMainHand();if(hand.getType().isAir()||plugin.worth(hand.getType())<0){p.sendMessage(plugin.message("&cThat item cannot be sold."));return true;}int amount=hand.getAmount();double total=plugin.worth(hand.getType())*amount;Material type=hand.getType();p.getInventory().setItemInMainHand(null);plugin.economy().deposit(p,total);p.sendMessage(plugin.message("&aSold "+amount+"x "+WorthCommand.pretty(type)+" for &e"+plugin.money(total)+"&a."));return true;}p.sendMessage(plugin.message("&eUse /sell to open the menu, /sell hand, or /sell all."));return true;}
}
