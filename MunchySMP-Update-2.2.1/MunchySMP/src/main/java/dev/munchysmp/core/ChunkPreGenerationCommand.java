package dev.munchysmp.core;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.StringUtil;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public final class ChunkPreGenerationCommand implements CommandExecutor, TabCompleter {
    private static final int OVERWORLD_RADIUS = 75000;
    private static final int OTHER_RADIUS = 25000;
    private static final int MAX_RADIUS = 75000;
    private static final int SAVE_EVERY = 100;
    private final MunchySMP plugin;
    private final File stateFile;
    private YamlConfiguration state;
    private BukkitTask task;
    private CommandSender statusAudience;
    private World world;
    private int radiusChunks, centerX, centerZ, x, z, dx, dz, legLength, legProgress, legsCompleted;
    private long generated, checked;
    private boolean running;

    public ChunkPreGenerationCommand(MunchySMP plugin) {
        this.plugin = plugin;
        this.stateFile = new File(plugin.getDataFolder(), "pregen.yml");
        this.state = YamlConfiguration.loadConfiguration(stateFile);
        loadSavedState();
    }

    private boolean allowed(CommandSender sender) {
        return sender instanceof ConsoleCommandSender || sender.hasPermission("munchysmp.owner")
                || sender.hasPermission("munchysmp.dev");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!allowed(sender)) {
            sender.sendMessage(plugin.message("&cOnly the Owner and Dev can manage pre-generation."));
            return true;
        }
        if (args.length == 0) { help(sender, label); return true; }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "start" -> start(sender, args);
            case "pause" -> pause(sender);
            case "resume", "continue" -> resume(sender);
            case "stop", "cancel" -> stop(sender);
            case "status", "progress" -> status(sender);
            default -> help(sender, label);
        }
        return true;
    }

    private void start(CommandSender sender, String[] args) {
        if (running || (world != null && radiusChunks > 0)) {
            sender.sendMessage(plugin.message("&cA pre-generation job already exists. Use /pregen stop first."));
            return;
        }
        World selected = null;
        if (args.length >= 2) selected = Bukkit.getWorld(args[1]);
        else {
            for (World candidate : Bukkit.getWorlds()) {
                if (candidate.getEnvironment() == World.Environment.NORMAL) { selected = candidate; break; }
            }
        }
        if (selected == null) {
            sender.sendMessage(plugin.message("&cWorld not found. Usage: /pregen start <world> [radius-blocks]"));
            return;
        }
        if (args.length > 3) { sender.sendMessage(plugin.message("&cUsage: /pregen start <world> [radius-blocks]")); return; }
        int radius = selected.getEnvironment() == World.Environment.NORMAL ? OVERWORLD_RADIUS : OTHER_RADIUS;
        if (args.length == 3) {
            try { radius = Integer.parseInt(args[2]); }
            catch (NumberFormatException ex) { sender.sendMessage(plugin.message("&cRadius must be a whole number.")); return; }
        }
        if (radius < 500 || radius > MAX_RADIUS) {
            sender.sendMessage(plugin.message("&cRadius must be between 500 and " + MAX_RADIUS + " blocks."));
            return;
        }
        world = selected;
        radiusChunks = (int) Math.ceil(radius / 16.0);
        Location spawn = world.getSpawnLocation();
        centerX = spawn.getBlockX() >> 4;
        centerZ = spawn.getBlockZ() >> 4;
        x = 0; z = 0; dx = 1; dz = 0; legLength = 1; legProgress = 0; legsCompleted = 0;
        generated = 0; checked = 0;
        saveState();
        run(sender);
        sender.sendMessage(plugin.message("&aStarted native pre-generation in &f" + world.getName()
                + " &awith a &f" + radius + " &ablock radius. No Chunky plugin is required."));
    }

    private void resume(CommandSender sender) {
        if (running) { sender.sendMessage(plugin.message("&ePre-generation is already running.")); return; }
        if (world == null || radiusChunks <= 0) { sender.sendMessage(plugin.message("&cNo saved pre-generation job. Use /pregen start.")); return; }
        if (Bukkit.getWorld(world.getName()) == null) { sender.sendMessage(plugin.message("&cThe saved world is not loaded.")); return; }
        run(sender);
        sender.sendMessage(plugin.message("&aResumed pre-generation in &f" + world.getName() + "&a."));
    }

    private void run(CommandSender audience) {
        statusAudience = audience;
        running = true;
        task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!running || world == null) return;
            int processed = 0;
            // One chunk per tick deliberately limits the extra work added to the server.
            while (processed < 1) {
                if (x * x + z * z <= radiusChunks * radiusChunks) {
                    if (!world.isChunkGenerated(centerX + x, centerZ + z)) {
                        world.loadChunk(centerX + x, centerZ + z, true);
                        generated++;
                        world.unloadChunkRequest(centerX + x, centerZ + z);
                    }
                    checked++;
                    processed++;
                }
                advanceSpiral();
                if (legLength > radiusChunks * 3 + 10) {
                    finish();
                    return;
                }
            }
            if (checked % SAVE_EVERY == 0) saveState();
            if (checked % 5000 == 0 && statusAudience != null) {
                statusAudience.sendMessage(plugin.message("&7Pre-generation: &f" + world.getName()
                        + " &7checked &f" + checked + " &7chunks; generated &f" + generated + "&7."));
            }
        }, 1L, 1L);
    }

    private void advanceSpiral() {
        x += dx; z += dz; legProgress++;
        if (legProgress == legLength) {
            legProgress = 0;
            int oldDx = dx; dx = -dz; dz = oldDx;
            legsCompleted++;
            if (legsCompleted % 2 == 0) legLength++;
        }
    }

    private void pause(CommandSender sender) {
        if (!running) { sender.sendMessage(plugin.message("&ePre-generation is not running.")); return; }
        running = false;
        if (task != null) task.cancel();
        task = null;
        saveState();
        sender.sendMessage(plugin.message("&ePre-generation paused. Use /pregen resume to continue."));
    }

    private void stop(CommandSender sender) {
        if (task != null) task.cancel();
        task = null; running = false; world = null; radiusChunks = 0;
        state = new YamlConfiguration();
        try { state.save(stateFile); } catch (IOException ex) { plugin.getLogger().warning("Could not clear pre-generation state: " + ex.getMessage()); }
        sender.sendMessage(plugin.message("&cPre-generation stopped and its saved progress cleared."));
    }

    private void finish() {
        running = false;
        if (task != null) task.cancel();
        task = null;
        if (statusAudience != null) statusAudience.sendMessage(plugin.message("&aPre-generation finished for &f" + world.getName() + "&a."));
        world = null; radiusChunks = 0;
        state = new YamlConfiguration();
        try { state.save(stateFile); } catch (IOException ex) { plugin.getLogger().warning("Could not clear completed pre-generation state: " + ex.getMessage()); }
    }

    private void status(CommandSender sender) {
        if (world == null || radiusChunks <= 0) {
            sender.sendMessage(plugin.message("&eNo active or paused pre-generation job."));
            return;
        }
        double percent = Math.min(100.0, checked * 100.0 / (Math.PI * radiusChunks * radiusChunks));
        sender.sendMessage(plugin.message("&eWorld: &f" + world.getName() + " &e| Radius: &f" + (radiusChunks * 16)
                + " &eblocks | Checked: &f" + checked + " &e| Newly generated: &f" + generated
                + " &e| Approx progress: &f" + String.format(Locale.US, "%.2f", percent) + "%"
                + " &e| State: " + (running ? "&aRunning" : "&ePaused")));
    }

    private void saveState() {
        if (world == null) return;
        state.set("world", world.getName()); state.set("radiusChunks", radiusChunks);
        state.set("centerX", centerX); state.set("centerZ", centerZ);
        state.set("x", x); state.set("z", z); state.set("dx", dx); state.set("dz", dz);
        state.set("legLength", legLength); state.set("legProgress", legProgress); state.set("legsCompleted", legsCompleted);
        state.set("generated", generated); state.set("checked", checked);
        try { state.save(stateFile); } catch (IOException ex) { plugin.getLogger().warning("Could not save pre-generation progress: " + ex.getMessage()); }
    }

    private void loadSavedState() {
        String name = state.getString("world");
        if (name == null) return;
        world = Bukkit.getWorld(name);
        if (world == null) {
            // Resolve it when the server has finished loading worlds.
            Bukkit.getScheduler().runTask(plugin, () -> { world = Bukkit.getWorld(name); });
        }
        radiusChunks = state.getInt("radiusChunks");
        centerX = state.getInt("centerX"); centerZ = state.getInt("centerZ");
        x = state.getInt("x"); z = state.getInt("z"); dx = state.getInt("dx", 1); dz = state.getInt("dz");
        legLength = state.getInt("legLength", 1); legProgress = state.getInt("legProgress"); legsCompleted = state.getInt("legsCompleted");
        generated = state.getLong("generated"); checked = state.getLong("checked");
    }

    private void help(CommandSender sender, String label) {
        sender.sendMessage(plugin.message("&eMunchySMP native chunk pre-generation:"));
        sender.sendMessage(plugin.message("&f/pregen start <world> [radius] &7- Overworld default 75000; Nether/End default 25000"));
        sender.sendMessage(plugin.message("&f/pregen pause &7- Pause and save progress"));
        sender.sendMessage(plugin.message("&f/pregen resume &7- Continue saved progress"));
        sender.sendMessage(plugin.message("&f/pregen status &7- View progress"));
        sender.sendMessage(plugin.message("&f/pregen stop &7- Stop and clear saved progress"));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!allowed(sender)) return Collections.emptyList();
        List<String> options = new ArrayList<>();
        if (args.length == 1) options.addAll(List.of("start", "pause", "resume", "status", "stop"));
        else if (args.length == 2 && args[0].equalsIgnoreCase("start")) {
            for (World candidate : Bukkit.getWorlds()) options.add(candidate.getName());
        } else if (args.length == 3 && args[0].equalsIgnoreCase("start")) {
            options.addAll(List.of("25000", "50000", "75000"));
        }
        return StringUtil.copyPartialMatches(args[args.length - 1], options, new ArrayList<>());
    }

    public void shutdown() {
        if (task != null) task.cancel();
        running = false;
        saveState();
    }
}
