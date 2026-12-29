package dev.munchysmp.core;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.GameRule;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerAdvancementDoneEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class SettingsCommand implements CommandExecutor, Listener {
    private static final String TITLE = "§5§lMunchySMP Settings";
    private static final double FAST_CRYSTAL_ATTACK_SPEED = 1024.0;
    private final MunchySMP plugin;

    public SettingsCommand(MunchySMP plugin) {
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(this, plugin);
        // Advancement announcements are handled per viewer by this class.
        for (org.bukkit.World world : Bukkit.getWorlds()) world.setGameRule(GameRule.ANNOUNCE_ADVANCEMENTS, false);
    }

    private String path(Player player, String setting) {
        return "settings.players." + player.getUniqueId() + "." + setting;
    }

    private boolean enabled(Player player, String setting) {
        return plugin.getConfig().getBoolean(path(player, setting), true);
    }

    private boolean staff(Player player) {
        return player.isOp() || player.hasPermission("munchysmp.admin")
                || player.hasPermission("munchysmp.owner") || player.hasPermission("munchysmp.dev");
    }

    private ItemStack button(Material material, String name, boolean active, String description) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName((active ? "§a" : "§c") + name + (active ? " §aON" : " §cOFF"));
        meta.setLore(List.of("§7" + description, "§eClick to toggle"));
        item.setItemMeta(meta);
        return item;
    }

    private void open(Player player) {
        Inventory inv = Bukkit.createInventory(null, 27, TITLE);
        inv.setItem(10, button(Material.WRITABLE_BOOK, "Achievements", enabled(player, "achievements"), "Show advancement announcements."));
        inv.setItem(11, button(Material.PAPER, "Death Messages", enabled(player, "death-messages"), "Show player death messages."));
        inv.setItem(12, button(Material.OAK_SIGN, "In-Game Chat", enabled(player, "chat"), "Show messages from public chat."));
        inv.setItem(13, button(Material.BOOK, "Private Messages", enabled(player, "private-messages"), "Allow incoming private messages."));
        inv.setItem(14, button(Material.ENDER_PEARL, "TP Requests", enabled(player, "tp-requests"), "Allow /tpa and /tpahere requests."));
        inv.setItem(15, button(Material.ZOMBIE_SPAWN_EGG, "Mob Spawning", plugin.getConfig().getBoolean("settings.mob-spawning", true), "Toggle natural mob spawning (staff only)."));
        inv.setItem(16, button(Material.END_CRYSTAL, "Fast Crystals", enabled(player, "fast-crystals"), "Faster crystal placement and breaking."));
        inv.setItem(22, button(Material.RED_BED, "Homes", true, "Open your homes with /home."));
        player.openInventory(inv);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(plugin.message("&cPlayers only."));
            return true;
        }
        open(player);
        return true;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!TITLE.equals(event.getView().getTitle())) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)
                || event.getClickedInventory() != event.getView().getTopInventory()) return;
        int slot = event.getRawSlot();
        String setting = switch (slot) {
            case 10 -> "achievements";
            case 11 -> "death-messages";
            case 12 -> "chat";
            case 13 -> "private-messages";
            case 14 -> "tp-requests";
            case 16 -> "fast-crystals";
            default -> null;
        };
        if (slot == 22) {
            player.closeInventory();
            player.performCommand("home");
            return;
        }
        if (slot == 15) {
            if (!staff(player)) {
                player.sendMessage(plugin.message("&cOnly staff can change natural mob spawning."));
                return;
            }
            boolean value = !plugin.getConfig().getBoolean("settings.mob-spawning", true);
            plugin.getConfig().set("settings.mob-spawning", value);
            plugin.saveConfig();
            player.sendMessage(plugin.message("&aNatural mob spawning " + (value ? "enabled." : "disabled.")));
            open(player);
            return;
        }
        if (setting == null) return;
        boolean value = !enabled(player, setting);
        plugin.getConfig().set(path(player, setting), value);
        plugin.saveConfig();
        if (setting.equals("fast-crystals")) updateFastCrystalAttackSpeed(player);
        player.sendMessage(plugin.message("&a" + setting.replace('-', ' ') + " " + (value ? "enabled." : "disabled.")));
        open(player);
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent event) {
        if (!plugin.getConfig().getBoolean("settings.chat-enabled", true)) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(plugin.message("&cPublic chat is currently disabled."));
            return;
        }
        event.getRecipients().removeIf(viewer -> !enabled(viewer, "chat"));
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        String message = event.getDeathMessage();
        event.setDeathMessage(null);
        if (message == null || message.isBlank()) return;
        Bukkit.getScheduler().runTask(plugin, () -> {
            for (Player viewer : Bukkit.getOnlinePlayers()) {
                if (enabled(viewer, "death-messages")) viewer.sendMessage(message);
            }
        });
    }

    @EventHandler
    public void onAdvancement(PlayerAdvancementDoneEvent event) {
        if (!enabled(event.getPlayer(), "achievements")) return;
        String key = event.getAdvancement().getKey().getKey();
        String message = "§a[Achievements] §f" + event.getPlayer().getName()
                + " §7has made the advancement §f" + key.replace('_', ' ') + "§7!";
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            if (enabled(viewer, "achievements")) viewer.sendMessage(message);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPrivateOrTeleportRequest(PlayerCommandPreprocessEvent event) {
        String raw = event.getMessage().substring(1).trim();
        if (raw.isEmpty()) return;
        String[] parts = raw.split("\\s+", 3);
        String command = parts[0].toLowerCase(Locale.ROOT);
        if (command.contains(":")) command = command.substring(command.indexOf(':') + 1);
        boolean privateMessage = List.of("msg", "message", "tell", "w", "whisper", "pm").contains(command);
        boolean teleportRequest = command.equals("tpa") || command.equals("tpahere");
        if ((!privateMessage && !teleportRequest) || parts.length < 2) return;
        Player target = Bukkit.getPlayerExact(parts[1]);
        if (target == null) return;
        String preference = privateMessage ? "private-messages" : "tp-requests";
        if (!enabled(target, preference)) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(plugin.message("&cThat player is not accepting "
                    + (privateMessage ? "private messages." : "teleport requests.")));
        }
    }

    private NamespacedKey fastCrystalModifierKey() {
        return new NamespacedKey(plugin, "fast_crystals_attack_speed");
    }

    private void updateFastCrystalAttackSpeed(Player player) {
        org.bukkit.attribute.AttributeInstance attackSpeed = player.getAttribute(Attribute.ATTACK_SPEED);
        if (attackSpeed == null) return;
        NamespacedKey key = fastCrystalModifierKey();
        attackSpeed.getModifiers().stream()
                .filter(modifier -> modifier.getKey().equals(key))
                .toList()
                .forEach(attackSpeed::removeModifier);

        if (enabled(player, "fast-crystals")
                && player.getInventory().getItemInMainHand().getType() == Material.END_CRYSTAL) {
            attackSpeed.addModifier(new AttributeModifier(
                    key, FAST_CRYSTAL_ATTACK_SPEED, AttributeModifier.Operation.ADD_NUMBER));
        }
    }

    @EventHandler
    public void onJoinFastCrystals(PlayerJoinEvent event) {
        updateFastCrystalAttackSpeed(event.getPlayer());
    }

    @EventHandler
    public void onHotbarChangeFastCrystals(PlayerItemHeldEvent event) {
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> updateFastCrystalAttackSpeed(player));
    }

    @EventHandler
    public void onQuitFastCrystals(PlayerQuitEvent event) {
        org.bukkit.attribute.AttributeInstance attackSpeed = event.getPlayer().getAttribute(Attribute.ATTACK_SPEED);
        if (attackSpeed == null) return;
        NamespacedKey key = fastCrystalModifierKey();
        attackSpeed.getModifiers().stream()
                .filter(modifier -> modifier.getKey().equals(key))
                .toList()
                .forEach(attackSpeed::removeModifier);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCrystalUse(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || !enabled(event.getPlayer(), "fast-crystals")) return;
        ItemStack held = event.getItem();
        if (held == null || held.getType() != Material.END_CRYSTAL) return;
        if (event.getAction().isRightClick()) {
            Player player = event.getPlayer();
            Bukkit.getScheduler().runTask(plugin, () -> player.setCooldown(Material.END_CRYSTAL, 0));
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onFastCrystalBreak(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof EnderCrystal)) return;
        if (!(event.getDamager() instanceof Player player) || !enabled(player, "fast-crystals")) return;
        event.getEntity().setNoDamageTicks(0);
    }

    @EventHandler
    public void onNaturalSpawn(CreatureSpawnEvent event) {
        if (!plugin.getConfig().getBoolean("settings.mob-spawning", true)
                && (event.getSpawnReason() == CreatureSpawnEvent.SpawnReason.NATURAL
                || event.getSpawnReason() == CreatureSpawnEvent.SpawnReason.CHUNK_GEN)) event.setCancelled(true);
    }

    @EventHandler
    public void onWorldLoad(WorldLoadEvent event) {
        event.getWorld().setGameRule(GameRule.ANNOUNCE_ADVANCEMENTS, false);
    }
}
