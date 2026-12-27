package dev.munchysmp.core;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.event.Listener;
import org.bukkit.event.EventHandler;
import org.bukkit.event.inventory.InventoryClickEvent;

import java.io.File;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.*;

public final class AuctionHouseCommand implements CommandExecutor, TabCompleter, Listener {
    private static final String GUI_TITLE = "§5§lAuction House";
    private final MunchySMP plugin;
    private final File file;
    private final YamlConfiguration data;
    private final Map<UUID,String> search = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<UUID,Boolean> mine = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<UUID,Boolean> high = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<UUID,Integer> page = new java.util.concurrent.ConcurrentHashMap<>();
    private final Set<UUID> waitingSearch = java.util.concurrent.ConcurrentHashMap.newKeySet();

    public AuctionHouseCommand(MunchySMP plugin) {
        this.plugin = plugin;
        file = new File(plugin.getDataFolder(), "auction.yml");
        data = YamlConfiguration.loadConfiguration(file);
    }

    private boolean save() {
        File temp = new File(file.getParentFile(), file.getName() + ".tmp");
        try {
            data.save(temp);
            try {
                Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            return true;
        } catch (IOException e) {
            plugin.getLogger().severe("Could not safely save auction.yml: " + e.getMessage());
            try { Files.deleteIfExists(temp.toPath()); } catch (IOException ignored) { }
            return false;
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(plugin.message("&cPlayers only."));
            return true;
        }
        if (args.length == 0 || args[0].equalsIgnoreCase("list")) { openGui(player); return true; }
        if (args[0].equalsIgnoreCase("sell")) {
            if (args.length < 2) {
                player.sendMessage(plugin.message("&eUsage: &f/ah sell <price> (examples: 1000, 1k, 1M, 1B, 1T)"));
                return true;
            }
            double price;
            try { price = parsePrice(args, 1); }
            catch (NumberFormatException e) { player.sendMessage(plugin.message("&cEnter a valid price, such as 1000, 1k, 1 million, 1M, 1 billion, 1B, 1 trillion or 1T.")); return true; }
            ItemStack hand = player.getInventory().getItemInMainHand();
            if (hand.getType().isAir() || !Double.isFinite(price) || price <= 0) {
                player.sendMessage(plugin.message("&cHold an item and enter a price above zero."));
                return true;
            }
            int max = plugin.getConfig().getInt("auction.max-listings-per-player", 10);
            long owned = data.getConfigurationSection("listings") == null ? 0 :
                    data.getConfigurationSection("listings").getKeys(false).stream()
                            .filter(id -> player.getUniqueId().toString().equals(data.getString("listings." + id + ".owner"))).count();
            if (owned >= max) {
                player.sendMessage(plugin.message("&cYou have reached your listing limit (" + max + ")."));
                return true;
            }
            String id = UUID.randomUUID().toString().substring(0, 8);
            data.set("listings." + id + ".owner", player.getUniqueId().toString());
            data.set("listings." + id + ".ownerName", player.getName());
            data.set("listings." + id + ".price", price);
            data.set("listings." + id + ".item", hand.clone());
            if (!save()) {
                data.set("listings." + id, null);
                player.sendMessage(plugin.message("&cCould not save the listing. Your item was not taken."));
                return true;
            }
            // Remove the held item only after its listing is safely persisted.
            player.getInventory().setItemInMainHand(null);
            player.sendMessage(plugin.message("&aListed your item as &e#" + id + " &afor &e" + plugin.money(price) + "&a."));
            return true;
        }
        if (args[0].equalsIgnoreCase("buy") && args.length == 2) {
            String path = "listings." + args[1];
            ItemStack item = data.getItemStack(path + ".item");
            if (item == null) { player.sendMessage(plugin.message("&cThat listing does not exist.")); return true; }
            UUID owner;
            try { owner = UUID.fromString(data.getString(path + ".owner", "")); }
            catch (IllegalArgumentException e) { player.sendMessage(plugin.message("&cInvalid listing owner.")); return true; }
            if (owner.equals(player.getUniqueId())) { player.sendMessage(plugin.message("&cYou cannot buy your own listing.")); return true; }
            double price = data.getDouble(path + ".price");
            if (!Double.isFinite(price) || price <= 0) {
                player.sendMessage(plugin.message("&cThis listing has an invalid price. Please contact staff."));
                return true;
            }
            // Simulate the complete insertion first. Inventory#addItem can partially
            // insert before returning leftovers, which would otherwise duplicate items
            // when the purchase is refunded but the listing remains active.
            ItemStack[] before = player.getInventory().getStorageContents();
            Inventory simulated = Bukkit.createInventory(null, before.length);
            simulated.setContents(cloneContents(before));
            if (!simulated.addItem(item.clone()).isEmpty()) {
                player.sendMessage(plugin.message("&cMake room in your inventory first."));
                return true;
            }
            if (!plugin.economy().withdraw(player, price)) {
                player.sendMessage(plugin.message("&cYou don't have enough money."));
                return true;
            }
            // Persist removal before delivering the item or paying the seller. If the
            // save fails, restore the in-memory listing and refund the buyer.
            ConfigurationSection listingSection = data.getConfigurationSection("listings." + args[1]);
            Map<String, Object> listingSnapshot = listingSection == null ? null : listingToMap(listingSection);
            data.set("listings." + args[1], null);
            if (!save()) {
                data.set("listings." + args[1], listingSnapshot);
                plugin.economy().deposit(player, price);
                player.sendMessage(plugin.message("&cPurchase could not be saved. You were refunded; try again."));
                return true;
            }
            player.getInventory().setStorageContents(simulated.getStorageContents());
            OfflinePlayer seller = Bukkit.getOfflinePlayer(owner);
            plugin.economy().deposit(seller, price);
            player.sendMessage(plugin.message("&aPurchased the listing for &e" + plugin.money(price) + "&a."));
            Player onlineSeller = Bukkit.getPlayer(owner);
            if (onlineSeller != null) onlineSeller.sendMessage(plugin.message("&aYour auction sold for &e" + plugin.money(price) + "&a."));
            return true;
        }
        if (args[0].equalsIgnoreCase("cancel") && args.length == 2) {
            String path = "listings." + args[1];
            if (!player.getUniqueId().toString().equals(data.getString(path + ".owner"))) {
                player.sendMessage(plugin.message("&cYou can only cancel your own listing."));
                return true;
            }
            ItemStack item = data.getItemStack(path + ".item");
            if (item == null || item.getType().isAir()) {
                player.sendMessage(plugin.message("&cThis listing has no valid item. Please contact staff."));
                return true;
            }
            ItemStack[] before = player.getInventory().getStorageContents();
            Inventory simulated = Bukkit.createInventory(null, before.length);
            simulated.setContents(cloneContents(before));
            if (!simulated.addItem(item.clone()).isEmpty()) {
                player.sendMessage(plugin.message("&cMake room in your inventory first."));
                return true;
            }
            ConfigurationSection listingSection = data.getConfigurationSection(path);
            Map<String, Object> listingSnapshot = listingSection == null ? null : listingToMap(listingSection);
            data.set(path, null);
            if (!save()) {
                data.set(path, listingSnapshot);
                player.sendMessage(plugin.message("&cCould not save the cancellation. Your item was not returned; try again."));
                return true;
            }
            player.getInventory().setStorageContents(simulated.getStorageContents());
            player.sendMessage(plugin.message("&aListing cancelled and item returned."));
            return true;
        }
        player.sendMessage(plugin.message("&eCommands: &f/ah, /ah sell <price>, /ah buy <id>, /ah cancel <id>"));
        return true;
    }



    private double parsePrice(String[] args, int start) {
        String input = String.join("", Arrays.copyOfRange(args, start, args.length))
                .replace(",", "").replace("_", "").trim().toLowerCase(Locale.ROOT);
        double multiplier = 1.0;
        if (input.endsWith("trillion")) { multiplier = 1_000_000_000_000d; input = input.substring(0, input.length() - 8); }
        else if (input.endsWith("billion")) { multiplier = 1_000_000_000d; input = input.substring(0, input.length() - 7); }
        else if (input.endsWith("million")) { multiplier = 1_000_000d; input = input.substring(0, input.length() - 7); }
        else if (input.endsWith("k")) { multiplier = 1_000d; input = input.substring(0, input.length() - 1); }
        else if (input.endsWith("m")) { multiplier = 1_000_000d; input = input.substring(0, input.length() - 1); }
        else if (input.endsWith("b")) { multiplier = 1_000_000_000d; input = input.substring(0, input.length() - 1); }
        else if (input.endsWith("t")) { multiplier = 1_000_000_000_000d; input = input.substring(0, input.length() - 1); }
        double value = Double.parseDouble(input) * multiplier;
        if (!Double.isFinite(value)) throw new NumberFormatException("Price is not finite");
        return value;
    }

    private Map<String, Object> listingToMap(ConfigurationSection section) {
        Map<String, Object> values = new HashMap<>();
        for (String key : section.getKeys(false)) values.put(key, section.get(key));
        return values;
    }

    private ItemStack[] cloneContents(ItemStack[] contents) {
        ItemStack[] copy = new ItemStack[contents.length];
        for (int i = 0; i < contents.length; i++) copy[i] = contents[i] == null ? null : contents[i].clone();
        return copy;
    }

    private void openGui(Player player) {
        UUID u=player.getUniqueId(); String q=search.getOrDefault(u,""); boolean own=mine.getOrDefault(u,false); boolean desc=high.getOrDefault(u,false);
        List<String> ids=new ArrayList<>(); ConfigurationSection sec=data.getConfigurationSection("listings");
        if(sec!=null) for(String id:sec.getKeys(false)){ String path="listings."+id; ItemStack it=data.getItemStack(path+".item"); if(it==null||it.getType().isAir())continue;
            if(own&&!u.toString().equals(data.getString(path+".owner")))continue;
            if(!q.isEmpty()&&!WorthCommand.pretty(it.getType()).toLowerCase(Locale.ROOT).contains(q.toLowerCase(Locale.ROOT)))continue; ids.add(id); }
        ids.sort((x,y)->{int c=Double.compare(data.getDouble("listings."+x+".price"),data.getDouble("listings."+y+".price"));return desc?-c:c;});
        int max=Math.max(0,(ids.size()-1)/45); int pg=Math.max(0,Math.min(page.getOrDefault(u,0),max)); page.put(u,pg);
        Inventory inv=Bukkit.createInventory(null,54,GUI_TITLE); int start=pg*45;
        for(int n=start;n<Math.min(ids.size(),start+45);n++){String id=ids.get(n),path="listings."+id; ItemStack stored=data.getItemStack(path+".item"); if(stored==null)continue;
            ItemStack display=stored.clone(); ItemMeta meta=display.getItemMeta(); meta.setDisplayName("§f"+WorthCommand.pretty(stored.getType()));
            boolean isMine=u.toString().equals(data.getString(path+".owner"));
            meta.setLore(List.of("§7Seller: §f"+data.getString(path+".ownerName","Unknown"),"§7Price: §a"+plugin.money(data.getDouble(path+".price")),"§8Listing: "+id,isMine?"§cClick to cancel and return":"§eClick to purchase")); display.setItemMeta(meta); inv.setItem(n-start,display); }
        if(ids.isEmpty())inv.setItem(22,named(Material.BARRIER,"§cNo matching listings","§7Try a different search or clear filters."));
        inv.setItem(45,named(Material.OAK_SIGN,"§eSearch items","§7Current: "+(q.isEmpty()?"All items":q),"§eClick and type in chat"));
        inv.setItem(46,named(Material.BARRIER,"§cClear search","§7Show all items"));
        inv.setItem(47,named(Material.PLAYER_HEAD,own?"§aMy Listings: ON":"§fMy Listings: OFF","§7Toggle your listings"));
        inv.setItem(49,named(Material.HOPPER,desc?"§eSort: Expensive first":"§eSort: Cheapest first","§7Click to reverse price order"));
        inv.setItem(51,named(Material.ARROW,"§dPrevious page","§7Page "+(pg+1)+"/"+(max+1)));
        inv.setItem(53,named(Material.ARROW,"§dNext page","§7Page "+(pg+1)+"/"+(max+1)));
        inv.setItem(48,named(Material.GOLD_INGOT,"§6Auction House","§7List: /ah sell <price>")); player.openInventory(inv);
    }
    private ItemStack named(Material material,String name,String... lore){ItemStack item=new ItemStack(material);ItemMeta meta=item.getItemMeta();meta.setDisplayName(name);meta.setLore(Arrays.asList(lore));item.setItemMeta(meta);return item;}
    @EventHandler public void onGuiClick(InventoryClickEvent event){
        if(!(event.getWhoClicked() instanceof Player p)||!GUI_TITLE.equals(event.getView().getTitle()))return; event.setCancelled(true); int slot=event.getRawSlot(); if(slot<0||slot>=54)return; UUID u=p.getUniqueId();
        if(slot==45){waitingSearch.add(u);p.closeInventory();p.sendMessage(plugin.message("&eType an item name to search, or clear to show all listings."));return;}
        if(slot==46){search.remove(u);page.put(u,0);openGui(p);return;} if(slot==47){mine.put(u,!mine.getOrDefault(u,false));page.put(u,0);openGui(p);return;}
        if(slot==49){high.put(u,!high.getOrDefault(u,false));page.put(u,0);openGui(p);return;} if(slot==51){page.put(u,page.getOrDefault(u,0)-1);openGui(p);return;} if(slot==53){page.put(u,page.getOrDefault(u,0)+1);openGui(p);return;} if(slot>=45)return;
        ItemStack clicked=event.getCurrentItem();if(clicked==null||!clicked.hasItemMeta()||clicked.getItemMeta().getLore()==null)return;
        for(String line:clicked.getItemMeta().getLore())if(line.startsWith("§8Listing: ")){String id=line.substring("§8Listing: ".length());
            String action=u.toString().equals(data.getString("listings."+id+".owner"))?"cancel":"buy"; onCommand(p,Bukkit.getPluginCommand("ah"),"ah",new String[]{action,id});if(p.isOnline())openGui(p);return;}
    }
    @EventHandler public void searchChat(org.bukkit.event.player.AsyncPlayerChatEvent e){UUID u=e.getPlayer().getUniqueId();if(!waitingSearch.remove(u))return;e.setCancelled(true);String q=e.getMessage().trim();if(q.equalsIgnoreCase("clear"))search.remove(u);else search.put(u,q);page.put(u,0);Player p=e.getPlayer();Bukkit.getScheduler().runTask(plugin,()->{if(p.isOnline())openGui(p);});}
    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) return List.of("list", "sell", "buy", "cancel");
        return Collections.emptyList();
    }
}
