package dev.munchysmp.core;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class CombatManager implements Listener {
    private static final long TAG_MS = 20_000L;
    private final JavaPlugin plugin;
    private static final Map<UUID, Long> taggedUntil = new ConcurrentHashMap<>();
    private BukkitTask ticker;

    public CombatManager(JavaPlugin plugin) {
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(this, plugin);
        ticker = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 5L, 5L);
    }

    private Player attacker(Entity entity) {
        if (entity instanceof Player player) return player;
        if (entity instanceof Projectile projectile && projectile.getShooter() instanceof Player player) return player;
        return null;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerDamage(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;
        Player damager = attacker(event.getDamager());
        if (damager == null || damager.equals(victim) || event.getFinalDamage() <= 0) return;
        tag(victim);
        tag(damager);
    }

    public static boolean isInCombat(UUID playerId) {
        Long expiry = taggedUntil.get(playerId);
        if (expiry == null) return false;
        if (expiry <= System.currentTimeMillis()) {
            taggedUntil.remove(playerId);
            return false;
        }
        return true;
    }

    private void tag(Player player) {
        long expiry = System.currentTimeMillis() + TAG_MS;
        taggedUntil.put(player.getUniqueId(), expiry);
        player.sendActionBar(Component.text("⚔ Combat: 20s", NamedTextColor.RED));
    }

    private void tick() {
        long now = System.currentTimeMillis();
        for (Player player : Bukkit.getOnlinePlayers()) {
            Long expiry = taggedUntil.get(player.getUniqueId());
            if (expiry == null) continue;
            long remaining = expiry - now;
            if (remaining <= 0) {
                taggedUntil.remove(player.getUniqueId());
                player.sendActionBar(Component.text("You are no longer in combat.", NamedTextColor.GREEN));
            } else {
                player.sendActionBar(Component.text("⚔ Combat: " + ((remaining + 999L) / 1000L) + "s", NamedTextColor.RED));
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        Long expiry = taggedUntil.get(event.getPlayer().getUniqueId());
        if (expiry == null) return;
        long remaining = expiry - System.currentTimeMillis();
        if (remaining <= 0) {
            taggedUntil.remove(event.getPlayer().getUniqueId());
            return;
        }
        event.setCancelled(true);
        event.getPlayer().sendMessage("§cYou cannot use commands while in combat. §7(" + ((remaining + 999L) / 1000L) + "s)");
    }

    @EventHandler public void onDeath(PlayerDeathEvent event) { taggedUntil.remove(event.getEntity().getUniqueId()); }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        Long expiry = taggedUntil.remove(id);
        if (expiry != null && expiry > System.currentTimeMillis()) {
            event.getPlayer().setHealth(0.0);
            event.getPlayer().sendMessage("§cYou left during combat and were killed.");
        }
    }
}