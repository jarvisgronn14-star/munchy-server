package dev.munchysmp.core;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import java.io.*;
import java.util.*;

/** Escrow-backed player buy orders. */
public final class OrdersCommand implements CommandExecutor, Listener {
    private static final String TITLE="§5§lPlayer Orders";
    private final MunchySMP plugin; private final File file; private final YamlConfiguration data;
    private final Map<UUID, Material> awaitingDetails = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<UUID, Integer> pickerPages = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<UUID,String> searches = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<UUID,Boolean> mineOnly = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<UUID,Boolean> highFirst = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<UUID,Integer> orderPages = new java.util.concurrent.ConcurrentHashMap<>();
    private final Set<UUID> awaitingSearch = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final String PICKER_TITLE="§5§lChoose Order Item";
    public OrdersCommand(MunchySMP plugin){this.plugin=plugin;file=new File(plugin.getDataFolder(),"orders.yml");data=YamlConfiguration.loadConfiguration(file);}
    private void save(){try{data.save(file);}catch(IOException e){plugin.getLogger().severe("Could not save orders.yml: "+e.getMessage());}}
    private void msg(Player p,String s){p.sendMessage(plugin.message(s));}
    private ItemStack named(Material m,String title,List<String> lore){ItemStack i=new ItemStack(m);ItemMeta meta=i.getItemMeta();meta.setDisplayName(title);meta.setLore(lore);i.setItemMeta(meta);return i;}
    private void open(Player p){
        UUID u=p.getUniqueId();String q=searches.getOrDefault(u,"");boolean mine=mineOnly.getOrDefault(u,false);boolean desc=highFirst.getOrDefault(u,false);
        List<String> ids=new ArrayList<>();ConfigurationSection sec=data.getConfigurationSection("orders");
        if(sec!=null)for(String id:sec.getKeys(false)){String path="orders."+id;Material m=Material.matchMaterial(data.getString(path+".material","STONE"));if(m==null||!m.isItem())continue;
            if(mine&&!u.toString().equals(data.getString(path+".owner")))continue;if(!q.isEmpty()&&!WorthCommand.pretty(m).toLowerCase(Locale.ROOT).contains(q.toLowerCase(Locale.ROOT)))continue;ids.add(id);}
        ids.sort((x,y)->{int c=Double.compare(data.getDouble("orders."+x+".price-each"),data.getDouble("orders."+y+".price-each"));return desc?-c:c;});
        int max=Math.max(0,(ids.size()-1)/45);int pg=Math.max(0,Math.min(orderPages.getOrDefault(u,0),max));orderPages.put(u,pg);Inventory inv=Bukkit.createInventory(null,54,TITLE);int start=pg*45;
        for(int n=start;n<Math.min(ids.size(),start+45);n++){String id=ids.get(n),path="orders."+id;Material m=Material.matchMaterial(data.getString(path+".material","STONE"));if(m==null)continue;
            int amount=data.getInt(path+".amount");double each=data.getDouble(path+".price-each");String owner=data.getString(path+".owner-name","Unknown");boolean own=u.toString().equals(data.getString(path+".owner"));
            ItemStack display=named(m,"§fBuy order: "+WorthCommand.pretty(m),List.of("§7Buyer: §f"+owner,"§7Wanted: §f"+amount,"§7Pays each: §a"+plugin.money(each),"§7Total escrow: §a"+plugin.money(each*amount),"§8Order: "+id,own?"§cClick to cancel and refund":"§eClick to fulfil"));display.setAmount(Math.min(64,Math.max(1,amount)));inv.setItem(n-start,display);}
        if(ids.isEmpty())inv.setItem(22,named(Material.BOOK,"§cNo matching orders",List.of("§7Try another search or clear filters.")));
        inv.setItem(45,named(Material.OAK_SIGN,"§eSearch orders",List.of("§7Current: "+(q.isEmpty()?"All items":q),"§eClick and type in chat")));
        inv.setItem(46,named(Material.BARRIER,"§cClear search",List.of("§7Show all orders")));
        inv.setItem(47,named(Material.PLAYER_HEAD,mine?"§aMy Orders: ON":"§fMy Orders: OFF",List.of("§7Toggle your own orders")));
        inv.setItem(48,named(Material.HOPPER,desc?"§eSort: Highest to Lowest":"§eSort: Cheapest to Highest",List.of("§7Sort by price each")));
        inv.setItem(49,named(Material.EMERALD,"§dCreate a buy order",List.of("§7Click to choose an item","§7Then enter amount and price in chat")));
        inv.setItem(51,named(Material.ARROW,"§dPrevious page",List.of("§7Page "+(pg+1)+"/"+(max+1))));inv.setItem(53,named(Material.ARROW,"§dNext page",List.of("§7Page "+(pg+1)+"/"+(max+1))));p.openInventory(inv);
    }
    @Override public boolean onCommand(CommandSender sender,Command command,String label,String[] args){if(!(sender instanceof Player p)){sender.sendMessage(plugin.message("&cPlayers only."));return true;}
        if(args.length==0||args[0].equalsIgnoreCase("gui")||args[0].equalsIgnoreCase("list")){open(p);return true;}
        if(args[0].equalsIgnoreCase("create")&&args.length==4){Material m=Material.matchMaterial(args[1]);int amount;double each;try{amount=Integer.parseInt(args[2]);each=Double.parseDouble(args[3]);}catch(Exception e){msg(p,"&cInvalid amount or price.");return true;}
            if(m==null||!m.isItem()||m.isAir()||amount<1||amount>2304||!Double.isFinite(each)||each<=0){msg(p,"&cUse a valid item, amount 1-2304 and price above zero.");return true;}double total=amount*each;if(!Double.isFinite(total)||!plugin.economy().withdraw(p,total)){msg(p,"&cYou do not have enough money for the escrow total "+plugin.money(total)+".");return true;}
            String id=UUID.randomUUID().toString().substring(0,8);String path="orders."+id;data.set(path+".owner",p.getUniqueId().toString());data.set(path+".owner-name",p.getName());data.set(path+".material",m.name());data.set(path+".amount",amount);data.set(path+".price-each",each);data.set(path+".created",System.currentTimeMillis());save();msg(p,"&aCreated order #"+id+" for "+amount+"x "+WorthCommand.pretty(m)+". Escrow: "+plugin.money(total));open(p);return true;}
        if(args[0].equalsIgnoreCase("cancel")&&args.length==2){String path="orders."+args[1];if(!p.getUniqueId().toString().equals(data.getString(path+".owner"))){msg(p,"&cYou can only cancel your own order.");return true;}double refund=data.getDouble(path+".amount")*data.getDouble(path+".price-each");data.set(path,null);save();plugin.economy().deposit(p,refund);msg(p,"&aOrder cancelled. Refunded "+plugin.money(refund)+".");open(p);return true;}
        msg(p,"&e/orders &7| &f/orders create <item> <amount> <price-each> &7| &f/orders cancel <id>");return true;}
    @EventHandler public void click(InventoryClickEvent e){
        if(!(e.getWhoClicked() instanceof Player p))return;String title=e.getView().getTitle();if(!TITLE.equals(title)&&!PICKER_TITLE.equals(title))return;e.setCancelled(true);int raw=e.getRawSlot();ItemStack item=e.getCurrentItem();
        if(PICKER_TITLE.equals(title)){if(item==null||item.getType().isAir())return;if(raw==45){openPicker(p,pickerPages.getOrDefault(p.getUniqueId(),0)-1);return;}if(raw==53){openPicker(p,pickerPages.getOrDefault(p.getUniqueId(),0)+1);return;}if(raw==49){p.closeInventory();return;}if(raw<0||raw>=45)return;Material chosen=item.getType();awaitingDetails.put(p.getUniqueId(),chosen);p.closeInventory();p.sendMessage(plugin.message("&eFor "+WorthCommand.pretty(chosen)+", type amount and price each in chat (example: 64 25). Type cancel to stop."));return;}
        if(raw<0||raw>=54)return;UUID u=p.getUniqueId();
        if(raw==45){awaitingSearch.add(u);p.closeInventory();p.sendMessage(plugin.message("&eType an item name to search orders, or clear to show all orders."));return;}
        if(raw==46){searches.remove(u);orderPages.put(u,0);open(p);return;}if(raw==47){mineOnly.put(u,!mineOnly.getOrDefault(u,false));orderPages.put(u,0);open(p);return;}
        if(raw==48){highFirst.put(u,!highFirst.getOrDefault(u,false));orderPages.put(u,0);open(p);return;}if(raw==49){openPicker(p);return;}if(raw==51){orderPages.put(u,orderPages.getOrDefault(u,0)-1);open(p);return;}if(raw==53){orderPages.put(u,orderPages.getOrDefault(u,0)+1);open(p);return;}
        if(raw>=45||item==null||!item.hasItemMeta()||item.getItemMeta().getLore()==null)return;for(String line:item.getItemMeta().getLore())if(line.startsWith("§8Order: ")){String id=line.substring("§8Order: ".length());if(u.toString().equals(data.getString("orders."+id+".owner")))cancelOrder(p,id);else fulfil(p,id);return;}
    }
    private void openPicker(Player p){openPicker(p,0);}
    private void openPicker(Player p,int page){
        List<Material> choices=new ArrayList<>();
        for(Material m:Material.values())if(m.isItem()&&!m.isAir())choices.add(m);
        choices.sort(Comparator.comparing(Material::name));
        int max=Math.max(0,(choices.size()-1)/45);page=Math.max(0,Math.min(page,max));pickerPages.put(p.getUniqueId(),page);
        Inventory inv=Bukkit.createInventory(null,54,PICKER_TITLE);int start=page*45;
        for(int slot=0;slot<45&&start+slot<choices.size();slot++){Material m=choices.get(start+slot);inv.setItem(slot,named(m,"§f"+WorthCommand.pretty(m),List.of("§eClick to choose this item")));}
        inv.setItem(45,named(Material.ARROW,"§dPrevious page",List.of("§7Page "+(page+1)+" of "+(max+1))));
        inv.setItem(49,named(Material.BARRIER,"§cClose",List.of("§7Close item selection")));
        inv.setItem(53,named(Material.ARROW,"§dNext page",List.of("§7Page "+(page+1)+" of "+(max+1))));p.openInventory(inv);
    }
    @EventHandler public void chat(AsyncPlayerChatEvent e){
        UUID searchId=e.getPlayer().getUniqueId();if(awaitingSearch.remove(searchId)){e.setCancelled(true);String q=e.getMessage().trim();if(q.equalsIgnoreCase("clear"))searches.remove(searchId);else searches.put(searchId,q);orderPages.put(searchId,0);Player searching=e.getPlayer();Bukkit.getScheduler().runTask(plugin,()->{if(searching.isOnline())open(searching);});return;}
        UUID id=e.getPlayer().getUniqueId();Material material=awaitingDetails.get(id);if(material==null)return;e.setCancelled(true);String input=e.getMessage().trim();
        if(input.equalsIgnoreCase("cancel")){awaitingDetails.remove(id);pickerPages.remove(id);e.getPlayer().sendMessage(plugin.message("&cOrder creation cancelled."));return;}
        String[] parts=input.split("\\s+");if(parts.length!=2){e.getPlayer().sendMessage(plugin.message("&cEnter amount and price each, e.g. 64 25, or type cancel."));return;}
        int amount;double each;try{amount=Integer.parseInt(parts[0]);each=Double.parseDouble(parts[1]);}catch(NumberFormatException ex){e.getPlayer().sendMessage(plugin.message("&cInvalid numbers. Example: 64 25"));return;}
        awaitingDetails.remove(id);pickerPages.remove(id);Player player=e.getPlayer();Bukkit.getScheduler().runTask(plugin,()->createFromGui(player,material,amount,each));
    }
    private void createFromGui(Player p,Material m,int amount,double each){
        if(!p.isOnline())return;if(amount<1||amount>2304||!Double.isFinite(each)||each<=0){msg(p,"&cUse amount 1-2304 and a price above zero.");return;}
        double total=amount*each;if(!Double.isFinite(total)||!plugin.economy().withdraw(p,total)){msg(p,"&cNot enough money for escrow: "+plugin.money(total));return;}
        String id=UUID.randomUUID().toString().substring(0,8);String path="orders."+id;data.set(path+".owner",p.getUniqueId().toString());data.set(path+".owner-name",p.getName());data.set(path+".material",m.name());data.set(path+".amount",amount);data.set(path+".price-each",each);data.set(path+".created",System.currentTimeMillis());save();msg(p,"&aCreated order #"+id+". Escrow: "+plugin.money(total));open(p);
    }
    private void cancelOrder(Player p,String id){String path="orders."+id;if(!p.getUniqueId().toString().equals(data.getString(path+".owner")))return;double refund=data.getDouble(path+".amount")*data.getDouble(path+".price-each");if(!Double.isFinite(refund)||refund<0){msg(p,"&cThis order has invalid escrow data; contact staff.");return;}data.set(path,null);save();plugin.economy().deposit(p,refund);msg(p,"&aOrder cancelled. Refunded "+plugin.money(refund)+".");open(p);}
    private void fulfil(Player seller,String id){String path="orders."+id;Material m=Material.matchMaterial(data.getString(path+".material","STONE"));int amount=data.getInt(path+".amount");double each=data.getDouble(path+".price-each");String ownerText=data.getString(path+".owner","");UUID owner;try{owner=UUID.fromString(ownerText);}catch(Exception ex){msg(seller,"&cThis order is invalid.");return;}if(owner.equals(seller.getUniqueId())){msg(seller,"&cYou cannot fulfil your own order.");return;}if(m==null||amount<1||each<=0){msg(seller,"&cThis order is invalid.");return;}
        int found=0;for(ItemStack stack:seller.getInventory().getStorageContents())if(stack!=null&&stack.getType()==m)found+=stack.getAmount();if(found<amount){msg(seller,"&cYou need "+amount+"x "+WorthCommand.pretty(m)+".");return;}
        Player buyer=Bukkit.getPlayer(owner);
        if(buyer==null){msg(seller,"&cThe buyer must be online to receive the items.");return;}
        ItemStack payment=new ItemStack(m,amount);Inventory simulated=Bukkit.createInventory(null,36);simulated.setContents(buyer.getInventory().getStorageContents().clone());
        if(!simulated.addItem(payment).isEmpty()){msg(seller,"&cThe buyer needs inventory space.");return;}
        buyer.getInventory().addItem(payment);
        int remaining=amount;ItemStack[] contents=seller.getInventory().getStorageContents();for(int i=0;i<contents.length&&remaining>0;i++){ItemStack stack=contents[i];if(stack==null||stack.getType()!=m)continue;int take=Math.min(remaining,stack.getAmount());stack.setAmount(stack.getAmount()-take);if(stack.getAmount()==0)contents[i]=null;remaining-=take;}seller.getInventory().setStorageContents(contents);
        data.set(path,null);save();double total=amount*each;plugin.economy().deposit(seller,total);msg(seller,"&aOrder fulfilled! You received "+plugin.money(total)+".");msg(buyer,"&aYour buy order was fulfilled by "+seller.getName()+".");open(seller);}
}
