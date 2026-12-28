package dev.munchysmp.core;

import org.bukkit.ChatColor;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;

public final class MunchySMP extends JavaPlugin {
    private EconomyManager economy;
    private ServerNpcManager npcManager;
    private ChunkPreGenerationCommand preGeneration;
    private FfaManager ffaManager;
    private WorldManager worldManager;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        worldManager = new WorldManager(this);
        for (org.bukkit.World world : getServer().getWorlds()) world.setGameRule(org.bukkit.GameRule.LOCATOR_BAR, false);
        applyWorthPriceUpdates();
        economy = new EconomyManager(this);

        WorthCommand worth = new WorthCommand(this);
        register("worth", worth);
        getServer().getPluginManager().registerEvents(worth, this);
        SellMultiplierManager multipliers = new SellMultiplierManager(this);
        register("multipliers", multipliers);
        SellCommand sell = new SellCommand(this, multipliers);
        register("sell", sell);
        getServer().getPluginManager().registerEvents(sell, this);
        register("bal", new BalanceCommand(this));
        register("pay", new PayCommand(this));
        register("munchysmp", new AdminCommand(this));
        AuctionHouseCommand auction = new AuctionHouseCommand(this);
        register("ah", auction);
        getServer().getPluginManager().registerEvents(auction, this);
        BountyCommand bounty = new BountyCommand(this);
        register("bounty", bounty);
        getServer().getPluginManager().registerEvents(bounty, this);
        HomeCommand homes = new HomeCommand(this);
        getServer().getPluginManager().registerEvents(homes, this);
        register("sethome", homes);
        register("home", homes);
        register("delhome", homes);
        register("rtp", new RandomTeleportCommand(this));
        TpaCommand tpa = new TpaCommand(this);
        for (String command : new String[]{"tpa", "tpahere", "tpaccept", "tpdeny", "tpcancel", "tpatoggle"}) register(command, tpa);
        register("settings", new SettingsCommand(this));
        RegionProtectionManager protection = new RegionProtectionManager(this);
        register("protect", protection);
        getServer().getPluginManager().registerEvents(protection, this);
        ffaManager = new FfaManager(this);
        register("ffa", ffaManager);
        OrdersCommand orders = new OrdersCommand(this);
        register("orders", orders);
        getServer().getPluginManager().registerEvents(orders, this);
        LeaderboardMenus leaderboards = new LeaderboardMenus(this);
        register("baltop", leaderboards);
        register("lead", leaderboards);
        npcManager = new ServerNpcManager(this, leaderboards);
        register("npc", npcManager);
        MenuCommand menu = new MenuCommand(this);
        register("menu", menu);
        getServer().getPluginManager().registerEvents(menu, this);
        CrateManager crates = new CrateManager(this);
        register("crates", crates);
        register("keyall", crates);
        register("stats", new StatsCommand(this));
        preGeneration = new ChunkPreGenerationCommand(this);
        register("chunkypregen", preGeneration);
        RewardShulkerManager rewardShulkers = new RewardShulkerManager(this, crates);
        ExpandedEnderChestManager expandedEnderChests = new ExpandedEnderChestManager(this);
        FeatureManager features = new FeatureManager(this, rewardShulkers, expandedEnderChests);
        GameplaySystems gameplay = new GameplaySystems(this);
        new CombatManager(this);
        new AutomatedSpawnerManager(this);
        for (String command : new String[]{"shards", "eco", "kit", "leaderboard", "playershop", "spawner", "discord"}) register(command, gameplay);
        for (String command : new String[]{"staffperms", "maintenance", "remove", "setrank", "delrank", "rank", "ftp", "staffmode", "vanish", "freeze", "unfreeze", "sus", "ban", "tempban", "kick", "mute", "tempmute", "unban", "unmute", "warn", "history", "staffchat", "invsee", "enderchest", "shop", "blocks", "sharddrill", "afk", "spawn", "tabip", "clientinfo", "ipcheck", "ipban", "afkset", "survival"}) {
            register(command, features);
        }

        getLogger().info("MunchySMP Core enabled.");
    }

    /**
     * Applies the approved MunchySMP 2.2.2 worth catalogue on every startup.
     * Prices are per item; unlisted items use the $2 fallback.
     */
    private void applyWorthPriceUpdates() {
        getConfig().set("worth.default-price", 2.00);
        String[] prices = {
            "BAMBOO=20", "BAMBOO_BLOCK=190", "KELP=10", "DRIED_KELP=15", "DRIED_KELP_BLOCK=185",
            "IRON_INGOT=20", "IRON_BLOCK=180", "RAW_IRON=12",
            "WHEAT=3", "WHEAT_SEEDS=1", "BREAD=8", "CARROT=3", "POTATO=3", "BAKED_POTATO=6",
            "BEETROOT=3", "BEETROOT_SEEDS=1", "MELON_SLICE=1", "MELON=8", "PUMPKIN=8",
            "PUMPKIN_SEEDS=2", "SUGAR_CANE=5", "SUGAR=6", "CACTUS=5", "COCOA_BEANS=5",
            "SWEET_BERRIES=3", "GLOW_BERRIES=8", "NETHER_WART=12", "BROWN_MUSHROOM=4",
            "RED_MUSHROOM=4", "APPLE=5", "GOLDEN_APPLE=100", "ENCHANTED_GOLDEN_APPLE=1500",
            "CHORUS_FRUIT=12", "POPPED_CHORUS_FRUIT=18", "HONEY_BOTTLE=15", "HONEYCOMB=10", "EGG=3",
            "COAL=5", "CHARCOAL=5", "RAW_GOLD=15", "GOLD_INGOT=25", "GOLD_BLOCK=225",
            "COPPER_INGOT=8", "COPPER_BLOCK=72", "RAW_COPPER=5", "LAPIS_LAZULI=8",
            "LAPIS_BLOCK=72", "REDSTONE=6", "REDSTONE_BLOCK=54", "QUARTZ=12", "QUARTZ_BLOCK=108",
            "AMETHYST_SHARD=15", "AMETHYST_BLOCK=60", "DIAMOND=60", "DIAMOND_BLOCK=540",
            "EMERALD=50", "EMERALD_BLOCK=450", "NETHERITE_SCRAP=250", "NETHERITE_INGOT=750",
            "NETHERITE_BLOCK=6750", "ANCIENT_DEBRIS=200", "FLINT=5", "GRAVEL=2", "OBSIDIAN=15",
            "CRYING_OBSIDIAN=30", "ENDER_PEARL=15",
            "ROTTEN_FLESH=2", "BONE=5", "BONE_MEAL=2", "STRING=5", "SPIDER_EYE=5",
            "GUNPOWDER=12", "SLIME_BALL=15", "MAGMA_CREAM=20", "BLAZE_ROD=30",
            "BLAZE_POWDER=15", "GHAST_TEAR=100", "PHANTOM_MEMBRANE=35", "LEATHER=8",
            "RABBIT_HIDE=5", "RABBIT_FOOT=40", "FEATHER=4", "INK_SAC=8", "GLOW_INK_SAC=20",
            "PRISMARINE_SHARD=15", "PRISMARINE_CRYSTALS=20", "NAUTILUS_SHELL=100",
            "SHULKER_SHELL=150", "WITHER_SKELETON_SKULL=500", "SKELETON_SKULL=100",
            "CREEPER_HEAD=150", "ZOMBIE_HEAD=100", "DRAGON_BREATH=100", "ARMADILLO_SCUTE=30",
            "TURTLE_SCUTE=50", "BREEZE_ROD=60", "WIND_CHARGE=15",
            "NETHERRACK=1", "SOUL_SAND=5", "SOUL_SOIL=5", "NETHER_BRICK=8",
            "NETHER_BRICKS=72", "CRIMSON_STEM=8", "WARPED_STEM=8", "CRIMSON_FUNGUS=8",
            "WARPED_FUNGUS=8", "GLOWSTONE_DUST=8", "GLOWSTONE=32", "SHROOMLIGHT=20",
            "BLACKSTONE=4", "BASALT=3", "POLISHED_BASALT=4", "MAGMA_BLOCK=10",
            "GILDED_BLACKSTONE=35", "NETHER_STAR=2500",
            "END_STONE=5", "END_STONE_BRICKS=8", "PURPUR_BLOCK=15", "PURPUR_PILLAR=15",
            "CHORUS_FLOWER=20", "END_ROD=20", "ELYTRA=2000", "DRAGON_EGG=5000",
            "OAK_LOG=5", "SPRUCE_LOG=5", "BIRCH_LOG=5", "JUNGLE_LOG=5", "ACACIA_LOG=5",
            "DARK_OAK_LOG=5", "MANGROVE_LOG=5", "CHERRY_LOG=5", "CRIMSON_STEM=8", "WARPED_STEM=8",
            "OAK_PLANKS=2", "SPRUCE_PLANKS=2", "BIRCH_PLANKS=2", "JUNGLE_PLANKS=2",
            "ACACIA_PLANKS=2", "DARK_OAK_PLANKS=2", "MANGROVE_PLANKS=2", "CHERRY_PLANKS=2",
            "STICK=1", "MOSS_BLOCK=5", "MOSS_CARPET=2", "DIRT=1", "COARSE_DIRT=2",
            "ROOTED_DIRT=3", "GRASS_BLOCK=3", "MUD=3", "CLAY=12", "BRICKS=8", "STONE=2",
            "COBBLESTONE=1", "STONE_BRICKS=3", "SMOOTH_STONE=3", "GRANITE=2", "DIORITE=2",
            "ANDESITE=2", "DEEPSLATE=3", "COBBLED_DEEPSLATE=2", "TUFF=3", "CALCITE=5",
            "DRIPSTONE_BLOCK=5", "POINTED_DRIPSTONE=4", "SAND=2", "RED_SAND=3",
            "SANDSTONE=4", "GLASS=3", "GLASS_PANE=1", "TERRACOTTA=5", "WHITE_CONCRETE=5",
            "WHITE_CONCRETE_POWDER=3", "WHITE_WOOL=5", "WHITE_CARPET=2", "SPONGE=100",
            "WET_SPONGE=80", "SEA_LANTERN=35", "PRISMARINE=15", "DARK_PRISMARINE=25",
            "SLIME_BLOCK=135", "HONEY_BLOCK=45", "HAY_BLOCK=20", "BOOKSHELF=30",
            "CHEST=15", "BARREL=15", "SHULKER_BOX=300",
            "BEEF=6", "COOKED_BEEF=10", "PORKCHOP=6", "COOKED_PORKCHOP=10",
            "CHICKEN=5", "COOKED_CHICKEN=9", "MUTTON=6", "COOKED_MUTTON=10",
            "RABBIT=6", "COOKED_RABBIT=10", "RABBIT_STEW=25", "MUSHROOM_STEW=15",
            "SUSPICIOUS_STEW=20", "COD=5", "COOKED_COD=8", "SALMON=7", "COOKED_SALMON=10",
            "TROPICAL_FISH=8", "PUFFERFISH=15", "COOKIE=4", "CAKE=25", "PUMPKIN_PIE=15",
            "GOLDEN_CARROT=40",
            "TOTEM_OF_UNDYING=500", "HEART_OF_THE_SEA=300", "CONDUIT=500", "TRIDENT=750",
            "RECOVERY_COMPASS=150", "ECHO_SHARD=100", "DISC_FRAGMENT_5=100",
            "SILENCE_ARMOR_TRIM_SMITHING_TEMPLATE=1000", "SNOUT_ARMOR_TRIM_SMITHING_TEMPLATE=300",
            "TRIAL_KEY=40", "OMINOUS_TRIAL_KEY=150", "OMINOUS_BOTTLE=50", "HEAVY_CORE=1000",
            "MACE=1500", "BEACON=3000", "ENCHANTED_BOOK=100", "NAME_TAG=30", "SADDLE=40",
            "IRON_HORSE_ARMOR=60", "GOLDEN_HORSE_ARMOR=100", "DIAMOND_HORSE_ARMOR=300",
            "SNIFFER_EGG=250",
            "REPEATER=15", "COMPARATOR=20", "OBSERVER=20", "PISTON=20", "STICKY_PISTON=35",
            "DISPENSER=15", "DROPPER=12", "HOPPER=40", "TARGET=20", "NOTE_BLOCK=15",
            "DAYLIGHT_DETECTOR=20", "CRAFTER=50", "REDSTONE_LAMP=15", "TNT=25",
            "MINECART=30", "HOPPER_MINECART=70", "CHEST_MINECART=45", "FURNACE_MINECART=45",
            "RAIL=2", "POWERED_RAIL=10", "DETECTOR_RAIL=8", "ACTIVATOR_RAIL=8",
            "ANVIL=100", "ENCHANTING_TABLE=150", "BREWING_STAND=40", "ENDER_CHEST=150",
            "PAPER=2", "BOOK=8", "WRITABLE_BOOK=15", "IRON_NUGGET=2", "GOLD_NUGGET=2",
            "BOWL=1", "FLOWER_POT=5", "PAINTING=10", "ITEM_FRAME=10", "GLOW_ITEM_FRAME=20",
            "ARMOR_STAND=15", "TORCH=2", "LANTERN=12", "SOUL_LANTERN=15", "CAMPFIRE=15",
            "SOUL_CAMPFIRE=20", "BUCKET=20", "WATER_BUCKET=25", "LAVA_BUCKET=35",
            "POWDER_SNOW_BUCKET=30", "FIREWORK_ROCKET=5", "FIREWORK_STAR=10", "MAP=20",
            "COMPASS=25", "CLOCK=25", "SPYGLASS=50", "BRUSH=20", "SHEARS=20",
            "FLINT_AND_STEEL=20", "FISHING_ROD=20", "BOW=25", "CROSSBOW=40", "SHIELD=40",
            "TURTLE_HELMET=100"
        };
        for (String entry : prices) {
            String[] parts = entry.split("=", 2);
            getConfig().set("worth." + parts[0].toLowerCase(java.util.Locale.ROOT),
                    Double.parseDouble(parts[1]));
        }
        // Apply equivalent prices to every colour variant, not only white.
        String[] colours = {"WHITE", "ORANGE", "MAGENTA", "LIGHT_BLUE", "YELLOW", "LIME",
                "PINK", "GRAY", "LIGHT_GRAY", "CYAN", "PURPLE", "BLUE", "BROWN", "GREEN",
                "RED", "BLACK"};
        for (String colour : colours) {
            getConfig().set("worth." + colour.toLowerCase(java.util.Locale.ROOT) + "_wool", 5.00);
            getConfig().set("worth." + colour.toLowerCase(java.util.Locale.ROOT) + "_carpet", 2.00);
            getConfig().set("worth." + colour.toLowerCase(java.util.Locale.ROOT) + "_concrete", 5.00);
            getConfig().set("worth." + colour.toLowerCase(java.util.Locale.ROOT) + "_concrete_powder", 3.00);
            getConfig().set("worth." + colour.toLowerCase(java.util.Locale.ROOT) + "_terracotta", 5.00);
        }
        // Equivalent basic wood forms share prices across the wood families.
        String[] woods = {"OAK", "SPRUCE", "BIRCH", "JUNGLE", "ACACIA", "DARK_OAK",
                "MANGROVE", "CHERRY"};
        for (String wood : woods) {
            String key = wood.toLowerCase(java.util.Locale.ROOT);
            getConfig().set("worth." + key + "_log", 5.00);
            getConfig().set("worth.stripped_" + key + "_log", 5.00);
            getConfig().set("worth." + key + "_wood", 10.00);
            getConfig().set("worth.stripped_" + key + "_wood", 10.00);
            getConfig().set("worth." + key + "_planks", 2.00);
            getConfig().set("worth." + key + "_slab", 1.00);
            getConfig().set("worth." + key + "_stairs", 2.00);
            getConfig().set("worth." + key + "_fence", 3.00);
            getConfig().set("worth." + key + "_fence_gate", 3.00);
            getConfig().set("worth." + key + "_door", 4.00);
            getConfig().set("worth." + key + "_trapdoor", 4.00);
            getConfig().set("worth." + key + "_button", 1.00);
            getConfig().set("worth." + key + "_pressure_plate", 2.00);
            getConfig().set("worth." + key + "_sign", 3.00);
            getConfig().set("worth." + key + "_hanging_sign", 5.00);
            getConfig().set("worth." + key + "_leaves", 2.00);
            getConfig().set("worth." + key + "_sapling", 3.00);
        }
        // MunchySMP custom high-value sell catalogue (per item).
        String[] customWorthPrices = {
            "NETHERITE_BLOCK=42000", "NETHERITE_INGOT=4750", "NETHER_STAR=4000",
            "ENCHANTED_GOLDEN_APPLE=3750", "BEACON=3000", "ELYTRA=2000", "MACE=1500",
            "NETHERITE_CHESTPLATE=1400", "DIAMOND_BLOCK=1200", "NETHERITE_LEGGINGS=1200",
            "NETHERITE_SCRAP=1000", "ANCIENT_DEBRIS=1000", "DRAGON_EGG=100000",
            "NETHERITE_HELMET=900", "HEAVY_CORE=800", "NETHERITE_BOOTS=720",
            "NETHERITE_AXE=540", "NETHERITE_PICKAXE=540", "SHULKER_BOX=400",
            "WITHER_SKELETON_SKULL=400", "NETHERITE_HOE=360", "NETHERITE_SWORD=360",
            "DIAMOND_CHESTPLATE=320", "DIAMOND_LEGGINGS=290", "GOLD_BLOCK=205",
            "CONDUIT=200", "DIAMOND_HELMET=200", "SHULKER_SHELL=200",
            "NETHERITE_SHOVEL=180", "DIAMOND_BOOTS=160", "RAW_GOLD_BLOCK=150",
            "TRIDENT=150", "DEEPSLATE_DIAMOND_ORE=140", "DIAMOND=140", "DIAMOND_ORE=140",
            "DIAMOND_AXE=120", "DIAMOND_PICKAXE=120", "RAW_IRON_BLOCK=100", "ANVIL=100",
            "ENCHANTING_TABLE=100", "TOTEM_OF_UNDYING=100", "GOLDEN_APPLE=90",
            "DIAMOND_HOE=80", "DIAMOND_SWORD=80", "HEART_OF_THE_SEA=80",
            "CHIPPED_ANVIL=60", "RECOVERY_COMPASS=60", "GOLDEN_CHESTPLATE=50",
            "GOLDEN_LEGGINGS=50", "CHAINMAIL_CHESTPLATE=40", "COPPER_BLOCK=40",
            "CHAINMAIL_LEGGINGS=40", "CREEPER_HEAD=40", "DIAMOND_HORSE_ARMOR=40",
            "DIAMOND_SHOVEL=40", "DRAGON_HEAD=40", "IRON_CHESTPLATE=40",
            "JUKEBOX=40", "NAUTILUS_SHELL=40", "NETHERITE_UPGRADE_SMITHING_TEMPLATE=40",
            "PIGLIN_HEAD=40", "SKELETON_SKULL=40", "ZOMBIE_HEAD=40",
            "EXPOSED_COPPER=40", "OXIDIZED_COPPER=40", "WAXED_COPPER_BLOCK=40",
            "WAXED_EXPOSED_COPPER=40", "WAXED_WEATHERED_COPPER=40",
            "WAXED_OXIDIZED_COPPER=40", "WEATHERED_COPPER=40"
        };
        for (String entry : customWorthPrices) {
            String[] parts = entry.split("=", 2);
            getConfig().set("worth." + parts[0].toLowerCase(java.util.Locale.ROOT),
                    Double.parseDouble(parts[1]));
        }
        String[] shulkerColours = {"WHITE", "ORANGE", "MAGENTA", "LIGHT_BLUE", "YELLOW", "LIME",
                "PINK", "GRAY", "LIGHT_GRAY", "CYAN", "PURPLE", "BLUE", "BROWN", "GREEN", "RED", "BLACK"};
        for (String colour : shulkerColours) {
            getConfig().set("worth." + colour.toLowerCase(java.util.Locale.ROOT) + "_shulker_box", 400.00);
        }
        saveConfig();
    }

    @Override
    public void onDisable() {
        if (npcManager != null) npcManager.shutdown();
        if (preGeneration != null) preGeneration.shutdown();
        if (ffaManager != null) ffaManager.shutdown();
        if (economy != null) economy.save();
    }

    private void register(String name, org.bukkit.command.CommandExecutor executor) {
        PluginCommand command = getCommand(name);
        if (command == null) {
            getLogger().severe("Command '" + name + "' is missing from plugin.yml");
            return;
        }
        command.setExecutor(executor);
        if (executor instanceof org.bukkit.command.TabCompleter completer) {
            command.setTabCompleter(completer);
        }
    }

    public EconomyManager economy() {
        return economy;
    }

    public WorldManager worlds() {
        return worldManager;
    }

    public FfaManager ffa() {
        return ffaManager;
    }

    public String message(String text) {
        String prefix = getConfig().getString("messages.prefix", "&8[&6MunchySMP&8] &r");
        return color(prefix + text);
    }

    public static String color(String text) {
        return ChatColor.translateAlternateColorCodes('&', text == null ? "" : text);
    }

    public double worth(org.bukkit.Material material) {
        if (material == null || material.isAir() || !material.isItem()) return -1.0;
        String key = "worth." + material.name().toLowerCase(java.util.Locale.ROOT);
        if (getConfig().contains(key)) return getConfig().getDouble(key, -1.0);
        return Math.max(0.0, getConfig().getDouble("worth.default-price", 0.05));
    }

    public static String compactNumber(long amount) {
        double abs = Math.abs((double) amount);
        if (abs < 1_000d) return String.format(java.util.Locale.US, "%,d", amount);
        return compactNumber((double) amount);
    }

    public static String compactNumber(double amount) {
        double abs = Math.abs(amount);
        String suffix = "";
        double scaled = amount;
        if (abs >= 1_000_000_000_000d) { scaled = amount / 1_000_000_000_000d; suffix = "T"; }
        else if (abs >= 1_000_000_000d) { scaled = amount / 1_000_000_000d; suffix = "B"; }
        else if (abs >= 1_000_000d) { scaled = amount / 1_000_000d; suffix = "m"; }
        else if (abs >= 1_000d) { scaled = amount / 1_000d; suffix = "k"; }
        java.text.DecimalFormatSymbols symbols = java.text.DecimalFormatSymbols.getInstance(java.util.Locale.US);
        if (suffix.isEmpty()) return new java.text.DecimalFormat("#,##0.##", symbols).format(amount);
        return new java.text.DecimalFormat("0.##", symbols).format(scaled) + suffix;
    }

    public String money(double amount) {
        String symbol = getConfig().getString("settings.currency-symbol", "$");
        return "§a" + symbol + compactNumber(amount);
    }
}
