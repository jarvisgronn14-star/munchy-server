package dev.munchysmp.core;

import org.bukkit.*;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.configuration.file.YamlConfiguration;
import java.io.File;
import java.io.IOException;
import java.util.*;

/** Four independent permanent sell progress tracks. Progress is always recorded at base value. */
public final class SellMultiplierManager implements org.bukkit.command.CommandExecutor, Listener {
    private static final long[] THRESHOLDS={0L,200000L,8500000L,33400000L,75000000L,133200000L,207900000L,299300000L,407400000L,532000000L,673300000L,831200000L,1005700000L,1196800000L,1404500000L,1628900000L,1869900000L,2127500000L,2401700000L,2692500000L,3000000000L};
    private final MunchySMP plugin; private final File file; private final NamespacedKey categoryKey;
    private static final String TITLE="§5§lSell Multipliers";
    public SellMultiplierManager(MunchySMP p){plugin=p;file=new File(p.getDataFolder(),"sell-multipliers.yml");categoryKey=new NamespacedKey(p,"multiplier_category");Bukkit.getPluginManager().registerEvents(this,p);}
    private YamlConfiguration load(){return YamlConfiguration.loadConfiguration(file);} private void save(YamlConfiguration y){try{plugin.getDataFolder().mkdirs();y.save(file);}catch(IOException e){plugin.getLogger().severe("Could not save sell multipliers: "+e.getMessage());}}
    public String category(Material m){String n=m.name();if(Set.of("BAMBOO","KELP","DRIED_KELP","SUGAR_CANE","CACTUS","PUMPKIN","MELON","MELON_SLICE","WHEAT","WHEAT_SEEDS","CARROT","POTATO","BEETROOT","BEETROOT_SEEDS","COCOA_BEANS","SWEET_BERRIES","GLOW_BERRIES","NETHER_WART","TORCHFLOWER_SEEDS","PITCHER_POD").contains(n))return "farming";if(n.contains("ORE")||Set.of("DIAMOND","EMERALD","IRON_INGOT","GOLD_INGOT","COPPER_INGOT","COAL","RAW_IRON","RAW_GOLD","RAW_COPPER","LAPIS_LAZULI","REDSTONE","QUARTZ","ANCIENT_DEBRIS","NETHERITE_SCRAP").contains(n))return "mining";if(Set.of("GUNPOWDER","BONE","STRING","BLAZE_ROD","ROTTEN_FLESH","ENDER_PEARL","SPIDER_EYE","SLIME_BALL","MAGMA_CREAM","GHAST_TEAR","PHANTOM_MEMBRANE","LEATHER","FEATHER","ARROW","PRISMARINE_SHARD","PRISMARINE_CRYSTALS").contains(n))return "mob_drops";return "other";}
    public double multiplier(Player p,String category){double total=load().getDouble(p.getUniqueId()+"."+category,0);int level=0;for(int i=0;i<THRESHOLDS.length;i++)if(total>=THRESHOLDS[i])level=i;return 1.0+level*0.1;}
    public double sellValue(Player p,Material m,int amount,double base){String c=category(m);return base*amount*multiplier(p,c);}
    public void record(Player p,Material m,int amount,double base){String c=category(m);YamlConfiguration y=load();String k=p.getUniqueId()+"."+c;y.set(k,y.getDouble(k,0)+base*amount);save(y);}
    private int level(Player p,String c){double total=load().getDouble(p.getUniqueId()+"."+c,0);int level=0;for(int i=0;i<THRESHOLDS.length;i++)if(total>=THRESHOLDS[i])level=i;return level;}
    private ItemStack icon(Material m,String title,String... lines){ItemStack i=new ItemStack(m);ItemMeta x=i.getItemMeta();x.setDisplayName(title);x.setLore(Arrays.asList(lines));i.setItemMeta(x);return i;}
    @Override public boolean onCommand(org.bukkit.command.CommandSender s,org.bukkit.command.Command c,String l,String[] a){if(!(s instanceof Player p)){s.sendMessage("Players only.");return true;}Inventory inv=Bukkit.createInventory(null,27,TITLE);String[] cats={"farming","mining","mob_drops","other"};Material[] mats={Material.WHEAT,Material.DIAMOND_ORE,Material.BONE,Material.OAK_LOG};for(int i=0;i<4;i++){String cat=cats[i];double total=load().getDouble(p.getUniqueId()+"."+cat,0);int level=level(p,cat);String label=cat.equals("mob_drops")?"Mob Drops":cat.equals("mining")?"Mining & Ores":cat.substring(0,1).toUpperCase(Locale.ROOT)+cat.substring(1);String next=level>=20?"§aMAX LEVEL":"§7Next: §f"+plugin.money(THRESHOLDS[level+1]);inv.setItem(10+i*2,icon(mats[i],"§d§l"+label,"§7Multiplier: §a"+String.format(Locale.US,"%.1f",1.0+level*.1)+"x","§7Base sales: §f"+plugin.money(total),next,"§7Level "+(level+1)+"/21"));}inv.setItem(22,icon(Material.BARRIER,"§cClose"));p.openInventory(inv);return true;}
    @EventHandler public void click(InventoryClickEvent e){if(e.getView().getTitle().equals(TITLE))e.setCancelled(true);}
}
