package dev.munchysmp.core;

import org.bukkit.*;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import java.io.File;
import java.io.IOException;
import java.util.*;

/** Account-based crate keys and preview/choose/confirm crate rewards. */
public final class CrateManager implements Listener, org.bukkit.command.CommandExecutor {
    private final MunchySMP plugin;
    private final File file;
    private final NamespacedKey actionKey;
    private final Map<UUID, Pending> pending = new HashMap<>();
    private static final String MAIN="§5§lMunchy Crates", REWARDS="§5§lCrate Rewards", CONFIRM="§5§lConfirm Crate Reward";
    private record Pending(String tier, ItemStack reward) {}
    public CrateManager(MunchySMP plugin){this.plugin=plugin;file=new File(plugin.getDataFolder(),"crate-keys.yml");actionKey=new NamespacedKey(plugin,"crate_action");Bukkit.getPluginManager().registerEvents(this,plugin);}
    private YamlConfiguration load(){return YamlConfiguration.loadConfiguration(file);}
    private void save(YamlConfiguration y){try{plugin.getDataFolder().mkdirs();y.save(file);}catch(IOException e){plugin.getLogger().severe("Could not save crate keys: "+e.getMessage());}}
    public static void addKey(MunchySMP plugin, UUID id, String tier, int amount){if(amount<=0)return;File f=new File(plugin.getDataFolder(),"crate-keys.yml");YamlConfiguration y=YamlConfiguration.loadConfiguration(f);String t=normal(tier);String p=id+"."+t;y.set(p,Math.max(0,y.getInt(p,0))+amount);try{plugin.getDataFolder().mkdirs();y.save(f);}catch(IOException e){plugin.getLogger().severe("Could not save crate keys: "+e.getMessage());}}
    private static String normal(String s){String t=s.toLowerCase(Locale.ROOT).replace("_key","").replace("_crate","");return Set.of("common","gold","mythic","amethyst").contains(t)?t:"common";}
    public static void migrateLegacyKeys(MunchySMP plugin, Player player){
        int common=0,gold=0,mythic=0,amethyst=0;
        for(int slot=0;slot<player.getInventory().getStorageContents().length;slot++){
            ItemStack item=player.getInventory().getItem(slot);
            if(item==null||item.getType()!=Material.TRIPWIRE_HOOK||!item.hasItemMeta())continue;
            ItemMeta meta=item.getItemMeta();String tier=meta.getPersistentDataContainer().get(new NamespacedKey(plugin,"crate_key_type"),PersistentDataType.STRING);
            if(tier==null&&meta.hasDisplayName()&&meta.getDisplayName().equals(MunchySMP.color("&6Munchy Crate Key")))tier="common_key";
            if(tier==null||!Set.of("common_key","gold_key","mythic_key","amethyst_key").contains(tier))continue;
            switch(tier){case "common_key"->common+=item.getAmount();case "gold_key"->gold+=item.getAmount();case "mythic_key"->mythic+=item.getAmount();case "amethyst_key"->amethyst+=item.getAmount();}
            player.getInventory().setItem(slot,null);
        }
        if(common>0)addKey(plugin,player.getUniqueId(),"common",common);if(gold>0)addKey(plugin,player.getUniqueId(),"gold",gold);if(mythic>0)addKey(plugin,player.getUniqueId(),"mythic",mythic);if(amethyst>0)addKey(plugin,player.getUniqueId(),"amethyst",amethyst);
    }
    private int keys(UUID id,String tier){return load().getInt(id+"."+tier,0);}
    public static int keyCount(MunchySMP plugin, UUID id, String tier){File f=new File(plugin.getDataFolder(),"crate-keys.yml");YamlConfiguration y=YamlConfiguration.loadConfiguration(f);return Math.max(0,y.getInt(id+"."+normal(tier),0));}
    private boolean consume(UUID id,String tier){YamlConfiguration y=load();String p=id+"."+tier;int n=y.getInt(p,0);if(n<1)return false;y.set(p,n-1);save(y);return true;}
    private boolean isOwnerOrDev(org.bukkit.command.CommandSender sender){return sender.hasPermission("munchysmp.owner")||sender.hasPermission("munchysmp.dev");}
    @Override public boolean onCommand(org.bukkit.command.CommandSender sender,org.bukkit.command.Command command,String label,String[] args){
        if(command.getName().equalsIgnoreCase("keyall") || (args.length>0&&args[0].equalsIgnoreCase("keyall"))){
            if(!isOwnerOrDev(sender)){sender.sendMessage("§cOnly the Owner and Dev can give crate keys.");return true;}
            String[] values=command.getName().equalsIgnoreCase("keyall")?args:Arrays.copyOfRange(args,1,args.length);
            int amount=0;try{if(values.length>0)amount=Integer.parseInt(values[0]);}catch(NumberFormatException ignored){}
            String tier=values.length>1?values[1].toLowerCase(Locale.ROOT):"common";
            if(amount<1||!Set.of("common","gold","mythic","amethyst").contains(tier)){sender.sendMessage("§cUsage: /keyall <amount> [common|gold|mythic|amethyst]");return true;}
            int count=0;
            for(Player online:Bukkit.getOnlinePlayers()){addKey(plugin,online.getUniqueId(),tier,amount);online.sendMessage("§d§lMunchySMP §7You received §e"+amount+" "+cap(tier)+" crate key(s) §7from a server key-all!");count++;}
            sender.sendMessage("§aGave "+amount+" "+tier+" key(s) to "+count+" online player(s).");return true;
        }
        if(args.length>=3&&args[0].equalsIgnoreCase("give")){
            if(!isOwnerOrDev(sender)){sender.sendMessage("§cOnly the Owner and Dev can give crate keys.");return true;}
            Player target=Bukkit.getPlayerExact(args[1]);int amount;try{amount=Integer.parseInt(args[2]);}catch(Exception e){amount=0;}
            String tier=args.length>3?args[3].toLowerCase(Locale.ROOT):"common";
            if(target==null||amount<1||!Set.of("common","gold","mythic","amethyst").contains(tier)){sender.sendMessage("§cUsage: /crates give <player> <amount> [common|gold|mythic|amethyst]");return true;}
            addKey(plugin,target.getUniqueId(),tier,amount);target.sendMessage("§d§lMunchySMP §7You received §e"+amount+" "+cap(tier)+" crate key(s)§7.");sender.sendMessage("§aAdded "+amount+" "+tier+" keys to "+target.getName()+".");return true;
        }
        if(!(sender instanceof Player p)){sender.sendMessage("Players only.");return true;}
        openMain(p);return true;
    }
    private ItemStack icon(Material m,String name,String... lore){ItemStack i=new ItemStack(m);ItemMeta x=i.getItemMeta();x.setDisplayName(name);x.setLore(Arrays.asList(lore));i.setItemMeta(x);return i;}
    private void mark(ItemStack i,String action){ItemMeta m=i.getItemMeta();m.getPersistentDataContainer().set(actionKey,PersistentDataType.STRING,action);i.setItemMeta(m);}
    public void open(Player player) { openMain(player); }
    public void openTier(Player player,String tier) { String selected=normal(tier==null?"common":tier); openRewards(player,selected); }
    private void openMain(Player p){Inventory inv=Bukkit.createInventory(null,27,MAIN);String[] tiers={"common","gold","mythic","amethyst"};Material[] mats={Material.WHITE_SHULKER_BOX,Material.YELLOW_SHULKER_BOX,Material.RED_SHULKER_BOX,Material.PURPLE_SHULKER_BOX};for(int n=0;n<4;n++){String t=tiers[n];ItemStack i=icon(mats[n],"§d§l"+cap(t)+" Crate","§7Keys: §f"+MunchySMP.compactNumber(keys(p.getUniqueId(),t)),"§eClick to preview rewards");mark(i,"tier:"+t);inv.setItem(10+n*2,i);}inv.setItem(22,icon(Material.BARRIER,"§cClose"));p.openInventory(inv);}
    private void openRewards(Player p,String tier){Inventory inv=Bukkit.createInventory(null,54,REWARDS+" "+cap(tier));List<ItemStack> rewards=rewards(tier);for(int n=0;n<rewards.size()&&n<45;n++){ItemStack show=rewards.get(n).clone();ItemMeta m=show.getItemMeta();List<String> lore=m.hasLore()?new ArrayList<>(m.getLore()):new ArrayList<>();lore.add("§eClick to select this reward");m.setLore(lore);m.getPersistentDataContainer().set(actionKey,PersistentDataType.STRING,"choose:"+tier+":"+n);show.setItemMeta(m);inv.setItem(n,show);}inv.setItem(49,icon(Material.ARROW,"§cBack to Crates"));p.openInventory(inv);}
    private void openConfirm(Player p,String tier,ItemStack reward){pending.put(p.getUniqueId(),new Pending(tier,reward.clone()));Inventory inv=Bukkit.createInventory(null,27,CONFIRM);inv.setItem(13,reward.clone());inv.setItem(11,icon(Material.LIME_STAINED_GLASS_PANE,"§a§lCONFIRM","§7Spend 1 "+cap(tier)+" key","§7Receive this item."));inv.setItem(15,icon(Material.RED_STAINED_GLASS_PANE,"§cCancel","§7Keep your key."));p.openInventory(inv);}
    @EventHandler public void click(InventoryClickEvent e){if(!(e.getWhoClicked() instanceof Player p))return;String title=e.getView().getTitle();if(!title.equals(MAIN)&&!title.startsWith(REWARDS+" ")&&!title.equals(CONFIRM))return;e.setCancelled(true);if(e.getClickedInventory()!=e.getView().getTopInventory())return;ItemStack i=e.getCurrentItem();if(i==null||!i.hasItemMeta())return;if(title.equals(MAIN)){String a=i.getItemMeta().getPersistentDataContainer().get(actionKey,PersistentDataType.STRING);if(a!=null&&a.startsWith("tier:"))openRewards(p,a.substring(5));else if(i.getType()==Material.BARRIER)p.closeInventory();return;}if(title.startsWith(REWARDS+" ")){if(i.getType()==Material.ARROW){openMain(p);return;}String a=i.getItemMeta().getPersistentDataContainer().get(actionKey,PersistentDataType.STRING);if(a==null||!a.startsWith("choose:"))return;String[] bits=a.split(":");int n;try{n=Integer.parseInt(bits[2]);}catch(Exception ex){return;}List<ItemStack> list=rewards(bits[1]);if(n>=0&&n<list.size())openConfirm(p,bits[1],list.get(n));return;}Pending choice=pending.get(p.getUniqueId());if(choice==null){openMain(p);return;}if(e.getRawSlot()==15){pending.remove(p.getUniqueId());openRewards(p,choice.tier());}else if(e.getRawSlot()==11){if(keys(p.getUniqueId(),choice.tier())<1){p.sendMessage("§cYou don't have a "+cap(choice.tier())+" key.");pending.remove(p.getUniqueId());openMain(p);return;}if(p.getInventory().firstEmpty()<0){p.sendMessage("§cMake room in your inventory first. Your key was not used.");return;}if(!consume(p.getUniqueId(),choice.tier()))return;p.getInventory().addItem(choice.reward().clone());pending.remove(p.getUniqueId());p.sendMessage("§aYou claimed: §d"+display(choice.reward())+"§a!");openMain(p);}}
    @EventHandler public void quit(org.bukkit.event.player.PlayerQuitEvent e){pending.remove(e.getPlayer().getUniqueId());}
    private String display(ItemStack i){return i.hasItemMeta()&&i.getItemMeta().hasDisplayName()?i.getItemMeta().getDisplayName():cap(i.getType().name().toLowerCase(Locale.ROOT).replace('_',' '));}
    private String cap(String s){return s.substring(0,1).toUpperCase(Locale.ROOT)+s.substring(1);}
    private ItemStack gear(Material mat,String name,Enchantment[] ench,int[] levels){ItemStack i=new ItemStack(mat);ItemMeta m=i.getItemMeta();m.setDisplayName("§d"+name);for(int n=0;n<ench.length;n++)m.addEnchant(ench[n],levels[n],true);i.setItemMeta(m);return i;}
    private ItemStack spawner(EntityType type){ItemStack i=new ItemStack(Material.SPAWNER);BlockStateMeta m=(BlockStateMeta)i.getItemMeta();CreatureSpawner s=(CreatureSpawner)m.getBlockState();s.setSpawnedType(type);m.setBlockState(s);m.setDisplayName("§d"+cap(type.name().toLowerCase(Locale.ROOT).replace('_',' '))+" Spawner");m.getPersistentDataContainer().set(new NamespacedKey(plugin,"stacked_spawner_type"),PersistentDataType.STRING,type.name());i.setItemMeta(m);return i;}
    private ItemStack shardTool(Material mat,String name,Enchantment last,int level,String id){ItemStack i=gear(mat,name,new Enchantment[]{Enchantment.EFFICIENCY,Enchantment.UNBREAKING,Enchantment.MENDING,last},new int[]{5,3,1,level});ItemMeta m=i.getItemMeta();m.setUnbreakable(true);m.getPersistentDataContainer().set(new NamespacedKey(plugin,"munchy_special_tool"),PersistentDataType.STRING,id);m.getPersistentDataContainer().set(new NamespacedKey(plugin,"munchy_tool_damage"),PersistentDataType.INTEGER,0);m.setLore(List.of("§dSpecial ability","§7Durability: 2500/2500"));i.setItemMeta(m);return i;}
    private List<ItemStack> rewards(String tier){List<ItemStack> r=new ArrayList<>();switch(tier){case "common"->{r.add(gear(Material.DIAMOND_HELMET,"Diamond Helmet",new Enchantment[]{Enchantment.PROTECTION,Enchantment.UNBREAKING,Enchantment.MENDING},new int[]{2,3,1}));r.add(gear(Material.DIAMOND_CHESTPLATE,"Diamond Chestplate",new Enchantment[]{Enchantment.PROTECTION,Enchantment.UNBREAKING,Enchantment.MENDING},new int[]{2,3,1}));r.add(gear(Material.DIAMOND_LEGGINGS,"Diamond Leggings",new Enchantment[]{Enchantment.BLAST_PROTECTION,Enchantment.UNBREAKING,Enchantment.MENDING},new int[]{2,3,1}));r.add(gear(Material.DIAMOND_BOOTS,"Diamond Boots",new Enchantment[]{Enchantment.BLAST_PROTECTION,Enchantment.UNBREAKING,Enchantment.MENDING},new int[]{2,3,1}));r.add(gear(Material.DIAMOND_SWORD,"Diamond Sword",new Enchantment[]{Enchantment.SHARPNESS,Enchantment.KNOCKBACK,Enchantment.UNBREAKING,Enchantment.MENDING,Enchantment.LOOTING},new int[]{5,1,3,1,3}));r.add(gear(Material.DIAMOND_PICKAXE,"Diamond Pickaxe",new Enchantment[]{Enchantment.SILK_TOUCH,Enchantment.EFFICIENCY,Enchantment.UNBREAKING,Enchantment.MENDING},new int[]{1,4,3,1}));r.add(gear(Material.DIAMOND_SHOVEL,"Diamond Shovel",new Enchantment[]{Enchantment.EFFICIENCY,Enchantment.UNBREAKING,Enchantment.MENDING},new int[]{4,3,1}));r.add(gear(Material.DIAMOND_AXE,"Diamond Axe",new Enchantment[]{Enchantment.EFFICIENCY,Enchantment.UNBREAKING,Enchantment.MENDING},new int[]{4,3,1}));}case "gold"->{r.add(spawner(EntityType.PIG));r.add(spawner(EntityType.COW));r.add(spawner(EntityType.SKELETON));r.add(spawner(EntityType.SPIDER));r.add(spawner(EntityType.CREEPER));}case "mythic"->{r.add(gear(Material.NETHERITE_HELMET,"Mythic Netherite Helmet",new Enchantment[]{Enchantment.PROTECTION,Enchantment.UNBREAKING,Enchantment.MENDING},new int[]{4,3,1}));r.add(gear(Material.NETHERITE_CHESTPLATE,"Mythic Netherite Chestplate",new Enchantment[]{Enchantment.PROTECTION,Enchantment.UNBREAKING,Enchantment.MENDING},new int[]{4,3,1}));r.add(gear(Material.NETHERITE_LEGGINGS,"Mythic Netherite Leggings",new Enchantment[]{Enchantment.BLAST_PROTECTION,Enchantment.UNBREAKING,Enchantment.MENDING},new int[]{4,3,1}));r.add(gear(Material.NETHERITE_BOOTS,"Mythic Netherite Boots",new Enchantment[]{Enchantment.BLAST_PROTECTION,Enchantment.FEATHER_FALLING,Enchantment.DEPTH_STRIDER,Enchantment.SOUL_SPEED,Enchantment.UNBREAKING,Enchantment.MENDING},new int[]{4,4,3,3,3,1}));r.add(gear(Material.NETHERITE_SWORD,"Mythic Netherite Sword",new Enchantment[]{Enchantment.SHARPNESS,Enchantment.FIRE_ASPECT,Enchantment.UNBREAKING,Enchantment.MENDING,Enchantment.LOOTING},new int[]{5,2,3,1,3}));r.add(gear(Material.NETHERITE_PICKAXE,"Mythic Netherite Pickaxe",new Enchantment[]{Enchantment.EFFICIENCY,Enchantment.UNBREAKING,Enchantment.MENDING,Enchantment.FORTUNE},new int[]{5,3,1,3}));r.add(gear(Material.NETHERITE_AXE,"Mythic Netherite Axe",new Enchantment[]{Enchantment.SHARPNESS,Enchantment.EFFICIENCY,Enchantment.UNBREAKING,Enchantment.MENDING},new int[]{5,5,3,1}));}case "amethyst"->{r.add(shardTool(Material.NETHERITE_PICKAXE,"Shard Pickaxe (Silk Touch)",Enchantment.SILK_TOUCH,1,"shard_silk_pick"));r.add(shardTool(Material.NETHERITE_PICKAXE,"Shard Pickaxe (Fortune III)",Enchantment.FORTUNE,3,"shard_fortune_pick"));r.add(shardTool(Material.NETHERITE_SHOVEL,"Shard Shovel",Enchantment.EFFICIENCY,5,"shard_shovel"));r.add(shardTool(Material.NETHERITE_AXE,"Shard Axe",Enchantment.EFFICIENCY,5,"shard_axe"));}}return r;}
}
