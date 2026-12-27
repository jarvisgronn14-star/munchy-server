package dev.munchysmp.core;

import org.bukkit.*;import org.bukkit.block.ShulkerBox;import org.bukkit.entity.Player;import org.bukkit.event.*;import org.bukkit.event.block.Action;import org.bukkit.event.player.PlayerInteractEvent;import org.bukkit.event.inventory.InventoryClickEvent;import org.bukkit.inventory.*;import org.bukkit.inventory.meta.*;import org.bukkit.persistence.PersistentDataType;import org.bukkit.NamespacedKey;import java.util.*;

/** Filled shulker items can be tagged by staff and used as choose-one reward boxes. */
public final class RewardShulkerManager implements Listener {
 private final MunchySMP plugin;private final CrateManager crates;private final NamespacedKey rewardKey,indexKey,tierKey;private final Map<UUID,Integer> selected=new HashMap<>();private final Map<UUID,ItemStack> previewBoxes=new HashMap<>();private static final String PREVIEW="§5§lSpawn Reward Shulker",CONFIRM="§5§lConfirm Shulker Reward";
 public RewardShulkerManager(MunchySMP p,CrateManager crates){plugin=p;this.crates=crates;rewardKey=new NamespacedKey(p,"munchy_reward_shulker");indexKey=new NamespacedKey(p,"munchy_reward_slot");tierKey=new NamespacedKey(p,"munchy_reward_tier");Bukkit.getPluginManager().registerEvents(this,p);}
 public boolean tag(Player p,String tier){String selectedTier=tier==null?"common":tier.toLowerCase(Locale.ROOT);if(!Set.of("common","gold","mythic","amethyst").contains(selectedTier)){p.sendMessage("§cChoose common, gold, mythic, or amethyst.");return false;}ItemStack held=p.getInventory().getItemInMainHand();if(held==null||!held.getType().name().endsWith("SHULKER_BOX")||!(held.getItemMeta() instanceof BlockStateMeta meta)){p.sendMessage("§cHold a filled shulker box first.");return false;}meta.getPersistentDataContainer().set(rewardKey,PersistentDataType.BYTE,(byte)1);\n   String tier=box.getPersistentDataContainer().get(tierKey,PersistentDataType.STRING);if(tier!=null)meta.getPersistentDataContainer().set(tierKey,PersistentDataType.STRING,tier);meta.getPersistentDataContainer().set(tierKey,PersistentDataType.STRING,selectedTier);List<String> lore=meta.hasLore()?new ArrayList<>(meta.getLore()):new ArrayList<>();lore.removeIf(line->line.startsWith("§dSpawn reward box")||line.startsWith("§7Crate type:"));lore.add("§dSpawn reward box");lore.add("§7Crate type: §f"+selectedTier.toUpperCase(Locale.ROOT));lore.add("§7Place and right-click to open this crate.");meta.setLore(lore);held.setItemMeta(meta);p.sendMessage("§aTagged this shulker as a §d"+selectedTier.toUpperCase(Locale.ROOT)+" §acrate. Place and right-click it to open that crate.");return true;}
 @EventHandler(priority=EventPriority.HIGHEST) public void interact(PlayerInteractEvent e){
  if(e.getHand()!=org.bukkit.inventory.EquipmentSlot.HAND||e.getAction()!=Action.RIGHT_CLICK_BLOCK)return;
  if(e.getClickedBlock()==null)return;
  org.bukkit.block.BlockState state=e.getClickedBlock().getState();
  if(!(state instanceof ShulkerBox box))return;
  if(box.getPersistentDataContainer().has(rewardKey,PersistentDataType.BYTE)){
   e.setCancelled(true);
   String tier=box.getPersistentDataContainer().get(tierKey,PersistentDataType.STRING);crates.openTier(e.getPlayer(),tier==null?"common":tier);
  }
 }
 @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void place(org.bukkit.event.block.BlockPlaceEvent e){
  ItemStack item=e.getItemInHand();
  if(item==null||!item.hasItemMeta()||!item.getItemMeta().getPersistentDataContainer().has(rewardKey,PersistentDataType.BYTE))return;
  org.bukkit.block.BlockState state=e.getBlockPlaced().getState();
  if(!(state instanceof ShulkerBox box))return;
  box.getPersistentDataContainer().set(rewardKey,PersistentDataType.BYTE,(byte)1);
  if(item.getItemMeta() instanceof BlockStateMeta itemMeta){String tier=itemMeta.getPersistentDataContainer().get(tierKey,PersistentDataType.STRING);if(tier!=null)box.getPersistentDataContainer().set(tierKey,PersistentDataType.STRING,tier);}
  box.update(true,false);
  e.getPlayer().sendMessage("§aReward crate placed! Right-click it to open the crate menu.");
 }
 @EventHandler(priority=EventPriority.HIGHEST) public void breakRewardBox(org.bukkit.event.block.BlockBreakEvent e){
  org.bukkit.block.BlockState state=e.getBlock().getState();
  if(!(state instanceof ShulkerBox box)||!box.getPersistentDataContainer().has(rewardKey,PersistentDataType.BYTE))return;
  ItemStack drop=new ItemStack(e.getBlock().getType());
  if(drop.getItemMeta() instanceof BlockStateMeta meta){
   meta.setBlockState(box);
   meta.getPersistentDataContainer().set(rewardKey,PersistentDataType.BYTE,(byte)1);
   String tier=box.getPersistentDataContainer().get(tierKey,PersistentDataType.STRING);if(tier!=null)meta.getPersistentDataContainer().set(tierKey,PersistentDataType.STRING,tier);
   List<String> lore=meta.hasLore()?new ArrayList<>(meta.getLore()):new ArrayList<>();
   if(!lore.contains("§dSpawn reward box"))lore.add("§dSpawn reward box");
   lore.add("§7Place and right-click to open the crate menu.");
   meta.setLore(lore);
   drop.setItemMeta(meta);
  }
  e.setDropItems(false);
  e.setExpToDrop(0);
  e.getBlock().getWorld().dropItemNaturally(e.getBlock().getLocation(),drop);
 }
 private void openPreview(Player p,ItemStack box){if(!(box.getItemMeta() instanceof BlockStateMeta meta)||!(meta.getBlockState() instanceof ShulkerBox state)){p.sendMessage("§cThat reward box is invalid.");return;}Inventory inv=Bukkit.createInventory(null,27,PREVIEW);ItemStack[] contents=state.getInventory().getContents();for(int i=0;i<contents.length;i++){ItemStack item=contents[i];if(item==null||item.getType().isAir())continue;ItemStack display=item.clone();ItemMeta im=display.getItemMeta();List<String> lore=im.hasLore()?new ArrayList<>(im.getLore()):new ArrayList<>();lore.add("§eClick to choose this reward");im.setLore(lore);im.getPersistentDataContainer().set(indexKey,PersistentDataType.INTEGER,i);display.setItemMeta(im);inv.setItem(i,display);}inv.setItem(22,button(Material.BARRIER,"§cClose"));previewBoxes.put(p.getUniqueId(),box.clone());p.openInventory(inv);}
 private ItemStack button(Material m,String name){ItemStack i=new ItemStack(m);ItemMeta x=i.getItemMeta();x.setDisplayName(name);i.setItemMeta(x);return i;}
 @EventHandler public void click(InventoryClickEvent e){if(!(e.getWhoClicked() instanceof Player p))return;String title=e.getView().getTitle();if(!title.equals(PREVIEW)&&!title.equals(CONFIRM))return;e.setCancelled(true);if(e.getClickedInventory()!=e.getView().getTopInventory())return;ItemStack clicked=e.getCurrentItem();if(title.equals(PREVIEW)){if(clicked==null||!clicked.hasItemMeta())return;Integer slot=clicked.getItemMeta().getPersistentDataContainer().get(indexKey,PersistentDataType.INTEGER);if(slot==null){if(clicked.getType()==Material.BARRIER)p.closeInventory();return;}selected.put(p.getUniqueId(),slot);Inventory confirm=Bukkit.createInventory(null,27,CONFIRM);confirm.setItem(13,clicked.clone());confirm.setItem(11,button(Material.LIME_CONCRETE,"§a§lCLAIM THIS REWARD"));confirm.setItem(15,button(Material.RED_CONCRETE,"§cBack"));p.openInventory(confirm);return;}if(clicked==null)return;if(e.getRawSlot()==15){Integer slot=selected.remove(p.getUniqueId());ItemStack box=previewBoxes.get(p.getUniqueId());if(box!=null)openPreview(p,box);return;}if(e.getRawSlot()!=11)return;Integer slot=selected.get(p.getUniqueId());if(slot==null)return;if(p.getInventory().firstEmpty()<0){p.sendMessage("§cMake room in your inventory first.");return;}ItemStack held=p.getInventory().getItemInMainHand();if(held==null||!held.hasItemMeta()||!held.getItemMeta().getPersistentDataContainer().has(rewardKey,PersistentDataType.BYTE)||!(held.getItemMeta() instanceof BlockStateMeta meta)||!(meta.getBlockState() instanceof ShulkerBox state)){p.sendMessage("§cHold the reward shulker in your main hand.");selected.remove(p.getUniqueId());return;}ItemStack reward=state.getInventory().getItem(slot);if(reward==null||reward.getType().isAir()){p.sendMessage("§cThat reward is no longer available.");openPreview(p,held);return;}ItemStack give=reward.clone();state.getInventory().setItem(slot,null);meta.setBlockState(state);held.setItemMeta(meta);p.getInventory().addItem(give);selected.remove(p.getUniqueId());previewBoxes.remove(p.getUniqueId());p.sendMessage("§aClaimed your selected spawn reward: §d"+give.getType().name().replace('_',' ')+" x"+give.getAmount());p.closeInventory();}
 @EventHandler public void quit(org.bukkit.event.player.PlayerQuitEvent e){selected.remove(e.getPlayer().getUniqueId());previewBoxes.remove(e.getPlayer().getUniqueId());}
}
