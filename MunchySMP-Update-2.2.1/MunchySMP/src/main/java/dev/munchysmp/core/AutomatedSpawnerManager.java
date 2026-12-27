package dev.munchysmp.core;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.SpawnerSpawnEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/** Automated, persistent drop storage for MunchySMP shop spawners. */
public final class AutomatedSpawnerManager implements Listener {
    private final MunchySMP plugin;
    private final File file;
    private final YamlConfiguration data;
    private final NamespacedKey typeKey;
    private static final String MAIN_TITLE = "§5§lSpawner Storage";
    private static final String FILTER_TITLE = "§5§lSpawner Filters";

    public AutomatedSpawnerManager(MunchySMP plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "automated-spawners.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
        this.typeKey = new NamespacedKey(plugin, "stacked_spawner_type");
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, this::produceForLoadedSpawners, 600L, 600L);
    }

    private void save() {
        try { data.save(file); }
        catch (IOException ex) { plugin.getLogger().severe("Could not save automated spawners: " + ex.getMessage()); }
    }

    private String key(Location l) {
        return l.getWorld().getUID() + "," + l.getBlockX() + "," + l.getBlockY() + "," + l.getBlockZ();
    }
    private String path(Location l) { return "spawners." + key(l); }
    private boolean isManaged(CreatureSpawner s) {
        return s.getPersistentDataContainer().has(typeKey, PersistentDataType.STRING);
    }
    private String mob(Location l) { return data.getString(path(l) + ".type", "SKELETON"); }
    private UUID owner(Location l) {
        try { return UUID.fromString(data.getString(path(l) + ".owner", "")); }
        catch (Exception ex) { return null; }
    }
    private List<ItemStack> contents(Location l) {
        List<ItemStack> out = new ArrayList<>();
        for (Object o : data.getList(path(l) + ".contents", List.of())) if (o instanceof ItemStack i && !i.getType().isAir()) out.add(i.clone());
        return out;
    }
    private Set<String> filters(Location l) { return new HashSet<>(data.getStringList(path(l) + ".filters")); }
    private void writeContents(Location l, List<ItemStack> items) { data.set(path(l) + ".contents", items); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (!(event.getBlockPlaced().getState() instanceof CreatureSpawner spawner)) return;
        ItemStack hand = event.getItemInHand();
        if (!hand.hasItemMeta()) return;
        String mob = hand.getItemMeta().getPersistentDataContainer().get(typeKey, PersistentDataType.STRING);
        if (mob == null) return;
        Location l = event.getBlockPlaced().getLocation();
        String p = path(l);
        data.set(p + ".type", mob);
        data.set(p + ".owner", event.getPlayer().getUniqueId().toString());
        data.set(p + ".contents", new ArrayList<ItemStack>());
        data.set(p + ".filters", new ArrayList<String>());
        spawner.getPersistentDataContainer().set(typeKey, PersistentDataType.STRING, mob);
        spawner.update(true, false);
        save();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSpawnerInteract(PlayerInteractEvent event) {
        if (event.getClickedBlock() == null || event.getClickedBlock().getType() != Material.SPAWNER) return;
        if (event.getAction() != org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK) return;
        if (!(event.getClickedBlock().getState() instanceof CreatureSpawner spawner) || !isManaged(spawner)) return;
        // Holding a matching custom spawner keeps the existing stack-upgrade mechanic.
        if (event.getItem() != null && event.getItem().hasItemMeta() &&
                event.getItem().getItemMeta().getPersistentDataContainer().has(typeKey, PersistentDataType.STRING)) return;
        event.setCancelled(true);
        Location l = event.getClickedBlock().getLocation();
        UUID owner = owner(l);
        if (owner != null && !owner.equals(event.getPlayer().getUniqueId()) && !event.getPlayer().hasPermission("munchysmp.admin")) {
            event.getPlayer().sendMessage("§cThis spawner belongs to another player."); return;
        }
        openMain(event.getPlayer(), l);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onVanillaSpawn(SpawnerSpawnEvent event) {
        if (event.getSpawner() != null && isManaged(event.getSpawner())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (event.getBlock().getType() == Material.SPAWNER && event.getPlayer().getGameMode() == GameMode.CREATIVE) {
            event.setDropItems(false);
            if (event.getBlock().getState() instanceof CreatureSpawner creativeSpawner && isManaged(creativeSpawner)) {
                data.set(path(event.getBlock().getLocation()), null);
                save();
            }
            return;
        }
        if (!(event.getBlock().getState() instanceof CreatureSpawner spawner) || !isManaged(spawner)) return;
        Location l = event.getBlock().getLocation();
        UUID owner = owner(l);
        if (owner != null && !owner.equals(event.getPlayer().getUniqueId()) && !event.getPlayer().hasPermission("munchysmp.admin")) {
            event.setCancelled(true); event.getPlayer().sendMessage("§cYou cannot break someone else's spawner."); return;
        }
        event.setDropItems(false);
        ItemStack item = new ItemStack(Material.SPAWNER);
        BlockStateMeta meta = (BlockStateMeta) item.getItemMeta();
        CreatureSpawner state = (CreatureSpawner) meta.getBlockState();
        try { state.setSpawnedType(EntityType.valueOf(mob(l))); } catch (Exception ignored) { }
        meta.setBlockState(state);
        meta.getPersistentDataContainer().set(typeKey, PersistentDataType.STRING, mob(l));
        meta.setDisplayName("§d" + pretty(mob(l)) + " Spawner");
        item.setItemMeta(meta);
        event.getBlock().getWorld().dropItemNaturally(l, item);
        for (ItemStack stack : contents(l)) event.getBlock().getWorld().dropItemNaturally(l, stack);
        data.set(path(l), null); save();
    }

    private void produceForLoadedSpawners() {
        ConfigurationSectionLike.forEach(data, id -> {
            String[] bits = id.split(",");
            if (bits.length != 4) return;
            try {
                World world = Bukkit.getWorld(UUID.fromString(bits[0]));
                if (world == null) return;
                int x = Integer.parseInt(bits[1]), y = Integer.parseInt(bits[2]), z = Integer.parseInt(bits[3]);
                if (!world.isChunkLoaded(x >> 4, z >> 4)) return;
                Location l = new Location(world, x, y, z);
                if (world.getBlockAt(x, y, z).getType() != Material.SPAWNER) { data.set("spawners." + id, null); return; }
                List<ItemStack> stored = contents(l);
                CreatureSpawner liveSpawner = (CreatureSpawner) world.getBlockAt(x, y, z).getState();
                int stackSize = liveSpawner.getPersistentDataContainer().getOrDefault(new NamespacedKey(plugin, "stacked_spawner_count"), PersistentDataType.INTEGER, 1);
                int drops = (1 + ThreadLocalRandom.current().nextInt(3)) * Math.max(1, Math.min(10, stackSize));
                for (int i = 0; i < drops; i++) addToStorage(stored, randomDrop(mob(l)));
                writeContents(l, stored);
                data.set(path(l) + ".last-production", System.currentTimeMillis());
            } catch (Exception ex) { plugin.getLogger().warning("Skipped invalid automated spawner entry " + id); }
        });
        save();
    }

    private ItemStack randomDrop(String mob) {
        List<Material> choices = switch (mob.toUpperCase(Locale.ROOT)) {
            case "COW" -> List.of(Material.LEATHER, Material.BEEF, Material.BEEF, Material.BEEF);
            case "PIG" -> List.of(Material.PORKCHOP);
            case "SPIDER" -> List.of(Material.STRING, Material.STRING, Material.STRING, Material.SPIDER_EYE);
            case "CREEPER" -> List.of(Material.GUNPOWDER);
            case "BLAZE" -> List.of(Material.BLAZE_ROD);
            case "IRON_GOLEM" -> List.of(Material.IRON_INGOT, Material.IRON_INGOT, Material.POPPY);
            case "ZOMBIFIED_PIGLIN" -> List.of(Material.ROTTEN_FLESH, Material.GOLD_NUGGET, Material.GOLD_NUGGET, Material.GOLD_INGOT);
            default -> List.of(Material.BONE, Material.BONE, Material.ARROW, Material.ARROW);
        };
        Material chosen = choices.get(ThreadLocalRandom.current().nextInt(choices.size()));
        return new ItemStack(chosen, 1 + ThreadLocalRandom.current().nextInt(3));
    }

    private void addToStorage(List<ItemStack> stored, ItemStack add) {
        for (ItemStack current : stored) {
            if (current.isSimilar(add) && current.getAmount() < current.getMaxStackSize()) {
                int moved = Math.min(add.getAmount(), current.getMaxStackSize() - current.getAmount());
                current.setAmount(current.getAmount() + moved); add.setAmount(add.getAmount() - moved);
                if (add.getAmount() <= 0) return;
            }
        }
        while (add.getAmount() > 0 && stored.size() < 54) {
            int n = Math.min(add.getAmount(), add.getMaxStackSize());
            stored.add(new ItemStack(add.getType(), n)); add.setAmount(add.getAmount() - n);
        }
    }

    private void openMain(Player p, Location l) {
        SpawnerHolder holder = new SpawnerHolder(l, false);
        Inventory inv = Bukkit.createInventory(holder, 54, MAIN_TITLE);
        holder.inventory = inv;
        List<ItemStack> stored = contents(l);
        for (int i = 0; i < Math.min(45, stored.size()); i++) inv.setItem(i, stored.get(i));
        inv.setItem(47, named(Material.GOLD_INGOT, "§6§lSell All Drops", "§7Sell every stored drop for money."));
        inv.setItem(49, named(Material.HOPPER, "§aCollect Available Drops", "§7Filtered items stay stored."));
        inv.setItem(51, named(Material.COMPARATOR, "§dItem Filters", "§7Choose which drops can be collected."));
        inv.setItem(53, named(Material.BARRIER, "§cClose", "§7Close this menu."));
        p.openInventory(inv);
    }

    private void openFilters(Player p, Location l) {
        SpawnerHolder holder = new SpawnerHolder(l, true);
        Inventory inv = Bukkit.createInventory(holder, 27, FILTER_TITLE);
        holder.inventory = inv;
        Set<String> filtered = filters(l);
        List<Material> possible = possibleDrops(mob(l));
        int slot = 0;
        for (Material material : possible) {
            ItemStack icon = new ItemStack(material); ItemMeta meta = icon.getItemMeta();
            boolean blocked = filtered.contains(material.name());
            meta.setDisplayName((blocked ? "§c[Filtered] " : "§a[Collected] ") + pretty(material.name()));
            meta.setLore(List.of("§7Click to " + (blocked ? "allow" : "filter") + " this item.", "§8Filtered drops remain in storage."));
            icon.setItemMeta(meta); inv.setItem(slot++, icon);
        }
        inv.setItem(22, named(Material.ARROW, "§dBack to Storage", "§7Return to stored drops."));
        p.openInventory(inv);
    }

    private List<Material> possibleDrops(String mob) {
        return switch (mob.toUpperCase(Locale.ROOT)) {
            case "COW" -> List.of(Material.LEATHER, Material.BEEF);
            case "PIG" -> List.of(Material.PORKCHOP);
            case "SPIDER" -> List.of(Material.STRING, Material.SPIDER_EYE);
            case "CREEPER" -> List.of(Material.GUNPOWDER);
            case "BLAZE" -> List.of(Material.BLAZE_ROD);
            case "IRON_GOLEM" -> List.of(Material.IRON_INGOT, Material.POPPY);
            case "ZOMBIFIED_PIGLIN" -> List.of(Material.ROTTEN_FLESH, Material.GOLD_NUGGET, Material.GOLD_INGOT);
            default -> List.of(Material.BONE, Material.ARROW);
        };
    }

    @EventHandler public void onGuiClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player p) || !(event.getView().getTopInventory().getHolder() instanceof SpawnerHolder holder)) return;
        event.setCancelled(true);
        if (event.getClickedInventory() != event.getView().getTopInventory()) return;
        int slot = event.getRawSlot(); Location l = holder.location;
        if (!holder.filters) {
            if (slot == 47) {
                List<ItemStack> stored = contents(l);
                List<ItemStack> keep = new ArrayList<>();
                double total = 0;
                int count = 0;
                for (ItemStack item : stored) {
                    double worth = plugin.worth(item.getType());
                    if (worth < 0) { keep.add(item); continue; }
                    total += worth * item.getAmount();
                    count += item.getAmount();
                }
                writeContents(l, keep);
                save();
                if (count > 0) {
                    plugin.economy().deposit(p, total);
                    p.sendMessage(plugin.message("&aSold " + count + " spawner drops for &e" + plugin.money(total) + "&a."));
                } else p.sendMessage(plugin.message("&cThere are no sellable drops stored."));
                openMain(p, l);
            } else if (slot == 49) {
                Set<String> filtered = filters(l); List<ItemStack> stored = contents(l); List<ItemStack> keep = new ArrayList<>();
                for (ItemStack item : stored) {
                    if (filtered.contains(item.getType().name())) { keep.add(item); continue; }
                    Map<Integer, ItemStack> overflow = p.getInventory().addItem(item.clone());
                    overflow.values().forEach(left -> keep.add(left));
                }
                writeContents(l, keep); save(); openMain(p, l);
            } else if (slot == 51) openFilters(p, l);
            else if (slot == 53) p.closeInventory();
        } else {
            if (slot == 22) { openMain(p, l); return; }
            ItemStack clicked = event.getCurrentItem(); if (clicked == null || clicked.getType().isAir()) return;
            Set<String> filtered = filters(l); String type = clicked.getType().name();
            if (!filtered.add(type)) filtered.remove(type);
            data.set(path(l) + ".filters", new ArrayList<>(filtered)); save(); openFilters(p, l);
        }
    }

    @EventHandler public void onGuiDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof SpawnerHolder) event.setCancelled(true);
    }

    private ItemStack named(Material type, String name, String lore) {
        ItemStack item = new ItemStack(type); ItemMeta meta = item.getItemMeta(); meta.setDisplayName(name); meta.setLore(List.of(lore)); item.setItemMeta(meta); return item;
    }
    private String pretty(String input) {
        String[] words = input.toLowerCase(Locale.ROOT).split("_"); StringJoiner out = new StringJoiner(" ");
        for (String word : words) out.add(Character.toUpperCase(word.charAt(0)) + word.substring(1)); return out.toString();
    }

    private static final class SpawnerHolder implements InventoryHolder {
        private final Location location; private final boolean filters; private Inventory inventory;
        private SpawnerHolder(Location location, boolean filters) { this.location = location.clone(); this.filters = filters; }
        @Override public Inventory getInventory() { return inventory; }
    }

    /** Tiny safe iterator wrapper for the loaded YAML spawner section. */
    private static final class ConfigurationSectionLike {
        static void forEach(YamlConfiguration yaml, java.util.function.Consumer<String> consumer) {
            if (yaml.getConfigurationSection("spawners") == null) return;
            for (String key : new ArrayList<>(yaml.getConfigurationSection("spawners").getKeys(false))) consumer.accept(key);
        }
    }
}
