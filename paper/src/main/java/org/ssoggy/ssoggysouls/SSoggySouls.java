package org.ssoggy.ssoggysouls;

import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.plugin.java.JavaPlugin;

import org.ssoggy.ssoggysouls.command.AdminCommand;
import org.ssoggy.ssoggysouls.command.AdminLogCommand;
import org.ssoggy.ssoggysouls.command.LeaveLimboCommand;
import org.ssoggy.ssoggysouls.command.ReviveCommand;
import org.ssoggy.ssoggysouls.command.SetLimboSpawnCommand;
import org.ssoggy.ssoggysouls.command.SetLivesCommand;
import org.ssoggy.ssoggysouls.command.StatusCommand;
import org.ssoggy.ssoggysouls.command.VisitLimboCommand;
import org.ssoggy.ssoggysouls.database.DatabaseInitializationException;
import org.ssoggy.ssoggysouls.database.DatabaseManager;
import org.ssoggy.ssoggysouls.hrm.ExtraLifeManager;
import org.ssoggy.ssoggysouls.hrm.HeadDropListener;
import org.ssoggy.ssoggysouls.hrm.HeadEffectsTask;
import org.ssoggy.ssoggysouls.hrm.RevivalStructureListener;
import org.ssoggy.ssoggysouls.hrm.ReviveSkullManager;
import org.ssoggy.ssoggysouls.listener.LimboServerListener;
import org.ssoggy.ssoggysouls.listener.MainServerListener;
import org.ssoggy.ssoggysouls.task.LimboCheckTask;
import org.ssoggy.ssoggysouls.task.MainReviveCheckTask;
import org.ssoggy.ssoggysouls.util.MessageUtil;
import org.ssoggy.ssoggysouls.util.SentrySupport;
import org.ssoggy.ssoggysouls.util.TimeUtil;
import org.ssoggy.ssoggysouls.util.UpdateChecker;

@SuppressWarnings("java:S6548")
public final class SSoggySouls extends JavaPlugin implements Listener, PluginContext {

    private static SSoggySouls instance;

    private DatabaseManager databaseManager;
    private boolean isLimboServer;
    private boolean debugMode;
    private UpdateChecker updateChecker;
    private String databaseType;

    // Store listeners to call refresh methods on config reload
    private MainServerListener mainServerListener;
    private LimboServerListener limboServerListener;

    private String mainServerName;
    private String limboServerName;

    private static final String DATABASE_SQLITE = "sqlite";
    private static final String DEFAULT_WORLD = "world";
    private static final String CFG_SPAWN_X = "limbo.spawn.x";
    private static final String CFG_SPAWN_Y = "limbo.spawn.y";
    private static final String CFG_SPAWN_Z = "limbo.spawn.z";
    private static final String CFG_SPAWN_YAW = "limbo.spawn.yaw";
    private static final String CFG_SPAWN_PITCH = "limbo.spawn.pitch";
    public static final String MODE_LIMBO = "limbo";
    public static final String MODE_SPECTATOR = "spectator";
    public static final String MODE_HYBRID = "hybrid";
    private static final String BORDER_EMPTY = "║                                                             ║";
    private static final String BORDER_TOP = "╔═════════════════════════════════════════════════════════════╗";
    private static final String BORDER_BOTTOM = "╚═════════════════════════════════════════════════════════════╝";
    private static final String ROLE_LIMBO = "Limbo";
    private static final String ROLE_MAIN = "Main";

    private int defaultLives;
    private long gracePeriodMillis;
    private int livesOnRevive;
    private int maxLives;

    private int sendToLimboDelayTicks;
    private boolean spectatorOnDeath;
    private boolean welcomeMessage;
    private boolean joinStatusMessage;
    private boolean detectHrmRevive;
    private String deathMode;
    private int hybridTimeoutSeconds;
    private boolean hybridBossBar;
    private org.bukkit.boss.BarColor hybridBossBarColor = org.bukkit.boss.BarColor.RED;
    private boolean tabLivesFooter;
    private int reviveCooldownSeconds;
    private boolean extraLifeEnabled;

    private boolean hrmEnabled;
    private boolean hrmDropHeads;
    private boolean hrmDeathLocationMsg;
    private boolean hrmStructureRevive;
    private boolean hrmLeaveStructureBase;
    private boolean hrmHeadEffects;
    private boolean hrmDeathSound;
    private boolean hrmReviveSound;
    private boolean hrmReviveSkullRecipe;
    private boolean hrmHeadPlaceAsBlock;
    private boolean hrmHeadNoDespawn;
    private boolean hrmHeadFireproof;
    private boolean hardcoreHearts;
    private boolean limboOpSecurityEnabled;
    private Set<String> limboTrustedAdmins;

    private boolean adminLogAllowAll;
    private Set<String> adminLogTrustedViewers;

    private final Map<String, Boolean> originalWorldHardcore = new HashMap<>();
    private ReviveSkullManager reviveSkullManager;
    private ExtraLifeManager extraLifeManager;
    private HeadDropListener headDropListener;

    private Location limboSpawn;

    @Override
    public void onEnable() {
        setInstance(this);
        SentrySupport.init(getLogger(), "ssoggysouls@" + getDescription().getVersion());

        setupConfigFile();

        for (World world : getServer().getWorlds()) {
            originalWorldHardcore.put(world.getName(), world.isHardcore());
        }

        loadConfigValues();

        getServer().getMessenger().registerOutgoingPluginChannel(this, "BungeeCord");
        getServer().getPluginManager().registerEvents(this, this);

        if (!initDatabase()) {
            return;
        }

        // Check version compatibility between Main and Limbo servers
        checkVersionCompatibility();

        registerCommands();

        if (isLimboServer) {
            enableLimboMode();
        } else {
            enableMainMode();
        }

        logStartupBanner();

        if (getConfig().getBoolean("check-for-updates", true)) {
            updateChecker = new UpdateChecker(this);
            updateChecker.checkForUpdates();
            // Re-check every 6h so long-running servers learn about new releases without a restart
            long intervalTicks = 6L * 60L * 60L * 20L;
            getServer().getScheduler().runTaskTimerAsynchronously(
                    this, updateChecker::checkForUpdates, intervalTicks, intervalTicks);
        }
    }

    /**
     * Notifies OPs/admins in-game when a newer release exists (the console banner is
     * easy to miss on a busy server).
     */
    @EventHandler
    public void onJoinNotifyUpdate(org.bukkit.event.player.PlayerJoinEvent event) {
        if (updateChecker == null) return;
        String latest = updateChecker.getPendingUpdateVersion();
        if (latest == null) return;
        org.bukkit.entity.Player player = event.getPlayer();
        if (!player.isOp() && !player.hasPermission("ssoggysouls.admin")) return;
        player.sendMessage(MessageUtil.get("update-available",
                "version", latest, "current", getPluginMeta().getVersion()));
        player.sendMessage(net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacyAmpersand()
                .deserialize(MessageUtil.getRaw("update-download"))
                .clickEvent(net.kyori.adventure.text.event.ClickEvent.openUrl("https://modrinth.com/project/Pb03qu6T"))
                .hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(
                        net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection()
                                .deserialize(MessageUtil.getRaw("update-download-hint")))));
    }

    private void setupConfigFile() {
        java.io.File configFile = new java.io.File(getDataFolder(), "config.yml");
        if (!configFile.exists()) {
            saveDefaultConfig();
            getLogger().info("""


                    ===============================================================

                                           SSOGGY SOULS

                    ===============================================================

                     The plugin is using SQLite (single-server mode) by default.

                     If you are setting up a Dual-Server Network (Main + Limbo),
                     you MUST stop the server, open config.yml, and change the
                     'database.type' to 'mysql', then fill in your DB details.

                     If you are using a single server, you can ignore this message.

                    ===============================================================

                    """);
        } else {
            // Existing config: add keys that are new in this version (saveDefaultConfig
            // alone never merges new keys into existing files, which would leave new
            // message/option keys missing after an upgrade).
            mergeMissingConfigDefaults();
        }
    }

    private void mergeMissingConfigDefaults() {
        try (java.io.InputStream in = getResource("config.yml")) {
            if (in == null) return;
            org.bukkit.configuration.file.YamlConfiguration defaults = org.bukkit.configuration.file.YamlConfiguration
                    .loadConfiguration(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8));
            org.bukkit.configuration.file.FileConfiguration cfg = getConfig();
            if (org.ssoggy.ssoggysouls.util.ConfigMergeUtil.addMissingKeys(cfg, defaults, "")) {
                saveConfig();
                getLogger().info("Added missing default config keys introduced by this version.");
            }
        } catch (Exception e) {
            getLogger().warning("Could not merge default config keys: " + e.getMessage());
        }
    }

    private boolean initDatabase() {
        String dbType = databaseType;

        if (isSqliteDatabaseType(dbType)) {
            databaseManager = new org.ssoggy.ssoggysouls.database.SQLiteManager(this);
        } else {
            databaseManager = new org.ssoggy.ssoggysouls.database.MySQLManager(this);
        }

        try {
            databaseManager.initialize();
            return true;
        } catch (DatabaseInitializationException e) {
            boolean isSqlite = isSqliteDatabaseType(dbType);
            getLogger().log(Level.SEVERE, "Failed to initialize the {0} database - disabling SSoggySouls.", isSqlite ? "SQLite" : "MySQL");
            getLogger().log(Level.SEVERE, isSqlite
                    ? "Check file permissions for the plugin data folder (SQLite needs to create ssoggysouls.db there)."
                    : "Check the database.* settings in config.yml (type, host, port, name, username, password, ssl-mode, table-name) - both Main and Limbo must use identical MySQL credentials.");
            getLogger().log(Level.SEVERE, "Initialization error details:", e);
            getServer().getPluginManager().disablePlugin(this);
            return false;
        }
    }

    private void logStartupBanner() {
        String mode = isLimboServer ? "LIMBO SERVER" : "MAIN SERVER";
        String version = getPluginMeta().getVersion();

        getLogger().info("");
        getLogger().info(BORDER_TOP);
        getLogger().info(BORDER_EMPTY);
        getLogger().info("║     ███████╗███████╗ ██████╗  ██████╗  ██████╗██╗   ██╗     ║");
        getLogger().info("║     ██╔════╝██╔════╝██╔═══██╗██╔════╝ ██╔════╝╚██╗ ██╔╝     ║");
        getLogger().info("║     ███████╗███████╗██║   ██║██║  ███╗██║  ███╗╚████╔╝      ║");
        getLogger().info("║     ╚════██║╚════██║██║   ██║██║   ██║██║   ██║ ╚██╔╝       ║");
        getLogger().info("║     ███████║███████║╚██████╔╝╚██████╔╝╚██████╔╝  ██║        ║");
        getLogger().info("║     ╚══════╝╚══════╝ ╚═════╝  ╚═════╝  ╚═════╝   ╚═╝        ║");
        getLogger().info(BORDER_EMPTY);
        getLogger().info("║         ███████╗ ██████╗ ██╗   ██╗██╗     ███████╗          ║");
        getLogger().info("║         ██╔════╝██╔═══██╗██║   ██║██║     ██╔════╝          ║");
        getLogger().info("║         ███████╗██║   ██║██║   ██║██║     ███████╗          ║");
        getLogger().info("║         ╚════██║██║   ██║██║   ██║██║     ╚════██║          ║");
        getLogger().info("║         ███████║╚██████╔╝╚██████╔╝███████╗███████║          ║");
        getLogger().info("║         ╚══════╝ ╚═════╝  ╚═════╝ ╚══════╝╚══════╝          ║");
        getLogger().info(BORDER_EMPTY);
        getLogger().log(Level.INFO, "║   Version: {0}║", String.format("%-49s", version));
        getLogger().log(Level.INFO, "║   Mode:    {0}║", String.format("%-49s", mode));
        getLogger().info(BORDER_EMPTY);
        getLogger().info("║        Hardcore Lives • Limbo Exile • Revive System         ║");
        getLogger().info(BORDER_EMPTY);
        getLogger().info(BORDER_BOTTOM);
        getLogger().info("");
    }

    @Override
    public void onDisable() {
        SentrySupport.close();
        getServer().getMessenger().unregisterOutgoingPluginChannel(this);

        if (hardcoreHearts) {
            for (World world : getServer().getWorlds()) {
                boolean original = originalWorldHardcore.getOrDefault(world.getName(), false);
                world.setHardcore(original);
            }
        }

        if (mainServerListener != null) {
            mainServerListener.shutdownHybridState();
        }
        if (reviveSkullManager != null) {
            reviveSkullManager.unregisterRecipe();
        }
        if (extraLifeManager != null) {
            extraLifeManager.unregisterRecipe();
        }

        if (databaseManager != null) {
            databaseManager.shutdown();
        }

        org.ssoggy.ssoggysouls.hrm.dlc.RevivalPlus.disable();

        getLogger().info("SSoggySouls disabled.");
        setInstance(null);
    }

    private static void setInstance(SSoggySouls value) {
        instance = value;
    }

    private void enableMainMode() {
        getLogger().info("Registering MAIN server listeners...");
        MainReviveCheckTask mainReviveCheckTask = new MainReviveCheckTask(this);
        mainServerListener = new MainServerListener(this, mainReviveCheckTask);
        getServer().getPluginManager().registerEvents(mainServerListener, this);

        int intervalSeconds = Math.max(1, getConfig().getInt("limbo.check-interval-seconds", 3));
        long intervalTicks = intervalSeconds * 20L;
        mainReviveCheckTask.runTaskTimer(this, 60L, intervalTicks);
        getLogger().log(Level.INFO, "Main revive check task started (every {0}s).", intervalSeconds);

        if (hrmEnabled) {
            headDropListener = new HeadDropListener(this);
            getServer().getPluginManager().registerEvents(headDropListener, this);
            getServer().getPluginManager().registerEvents(
                    new RevivalStructureListener(this), this);

            // Always scheduled; the task checks the toggle each run so /psadmin reload and
            // /revivalconfig can enable/disable it without a restart
            new HeadEffectsTask(this).runTaskTimer(this, 20L, 20L);

            if (hrmReviveSkullRecipe) {
                reviveSkullManager = new ReviveSkullManager(this);
                reviveSkullManager.registerRecipe();
                getServer().getPluginManager().registerEvents(reviveSkullManager, this);
                getLogger().info("HRM revive skull recipe and menu registered.");
            }

            getLogger().info("Built-in HRM features enabled.");
        }

        if (extraLifeEnabled) {
            extraLifeManager = new ExtraLifeManager(this);
            extraLifeManager.registerRecipe();
            getServer().getPluginManager().registerEvents(extraLifeManager, this);
            getLogger().info("Extra Life recipe and listener registered.");
        }

        // Initialize Hardcore Revive DLC features
        org.ssoggy.ssoggysouls.hrm.dlc.RevivalPlus.enable(this);
    }

    private void enableLimboMode() {
        getLogger().info("Registering LIMBO server listeners and tasks...");
        LimboCheckTask limboCheckTask = new LimboCheckTask(this);
        limboServerListener = new LimboServerListener(this, limboCheckTask);
        getServer().getPluginManager().registerEvents(limboServerListener, this);

        int intervalSeconds = Math.max(1, getConfig().getInt("limbo.check-interval-seconds", 3));
        long intervalTicks = intervalSeconds * 20L;
        limboCheckTask.runTaskTimer(this, 60L, intervalTicks);
        getLogger().log(Level.INFO, "Limbo check task started (every {0}s).", intervalSeconds);
    }

    private void registerCommands() {
        ReviveCommand reviveCmd = new ReviveCommand(this);
        PluginCommand revive = Objects.requireNonNull(getCommand("revive"));
        revive.setExecutor(reviveCmd);
        revive.setTabCompleter(reviveCmd);

        StatusCommand statusCmd = new StatusCommand(this);
        PluginCommand hlstatus = Objects.requireNonNull(getCommand("pstatus"));
        hlstatus.setExecutor(statusCmd);
        hlstatus.setTabCompleter(statusCmd);

        SetLivesCommand setLivesCmd = new SetLivesCommand(this);
        PluginCommand hlsetlives = Objects.requireNonNull(getCommand("psetlives"));
        hlsetlives.setExecutor(setLivesCmd);
        hlsetlives.setTabCompleter(setLivesCmd);

        AdminCommand adminCmd = new AdminCommand(this);
        PluginCommand hladmin = Objects.requireNonNull(getCommand("psadmin"));
        hladmin.setExecutor(adminCmd);
        hladmin.setTabCompleter(adminCmd);

        AdminLogCommand adminLogCmd = new AdminLogCommand(this);
        PluginCommand adminlog = Objects.requireNonNull(getCommand("adminlog"));
        adminlog.setExecutor(adminLogCmd);

        // Register the travel commands on BOTH server roles: the command classes guard
        // the wrong-server case with a friendly message (matching the loaders), instead of
        // the command silently doing nothing / showing the raw plugin.yml usage line.
        PluginCommand visitLimbo = Objects.requireNonNull(getCommand(MODE_LIMBO));
        visitLimbo.setExecutor(new VisitLimboCommand(this));

        PluginCommand leaveLimbo = Objects.requireNonNull(getCommand("leavelimbo"));
        leaveLimbo.setExecutor(new LeaveLimboCommand(this));

        PluginCommand setSpawn = Objects.requireNonNull(getCommand("setlimbospawn"));
        setSpawn.setExecutor(new SetLimboSpawnCommand(this));
    }

    public void loadConfigValues() {
        reloadConfig();
        FileConfiguration cfg = getConfig();

        databaseType = normalizeConfigValue(cfg.getString("database.type", DATABASE_SQLITE));
        if (databaseType.isEmpty()) {
            databaseType = DATABASE_SQLITE;
        }
        isLimboServer = cfg.getBoolean("is-limbo-server", false);
        if (isSingleServerMode() && isLimboServer) {
            getLogger().info("SQLite single-server mode ignores is-limbo-server; starting in main spectator mode.");
            isLimboServer = false;
        }
        debugMode = cfg.getBoolean("debug", false);
        mainServerName = cfg.getString("main-server-name", "main");
        limboServerName = cfg.getString("limbo-server-name", MODE_LIMBO);
        if (!isSingleServerMode()) {
            if (mainServerName == null || mainServerName.isBlank()) {
                getLogger().warning("main-server-name is blank - proxy transfers to the Main server will fail. Set it to the server name from your proxy config (velocity.toml).");
            }
            if (limboServerName == null || limboServerName.isBlank()) {
                getLogger().warning("limbo-server-name is blank - proxy transfers to the Limbo server will fail. Set it to the server name from your proxy config (velocity.toml).");
            }
        }

        defaultLives = cfg.getInt("lives.default", 2);
        gracePeriodMillis = loadGracePeriod(cfg);
        livesOnRevive = cfg.getInt("lives.on-revive", 1);
        maxLives = cfg.getInt("lives.max-lives", 5);
        if (defaultLives < 0) {
            getLogger().warning("lives.default is negative (" + defaultLives + "); treating as 0.");
            defaultLives = 0;
        }
        if (livesOnRevive < 0) {
            getLogger().warning("lives.on-revive is negative (" + livesOnRevive + "); treating as 0.");
            livesOnRevive = 0;
        }
        if (maxLives < 1) {
            getLogger().warning("lives.max-lives is " + maxLives + " (must be at least 1); using 1.");
            maxLives = 1;
        }
        if (defaultLives > maxLives) {
            getLogger().warning("lives.default (" + defaultLives + ") exceeds lives.max-lives (" + maxLives + "); new players will start capped.");
        }

        sendToLimboDelayTicks = cfg.getInt("main.send-to-limbo-delay-ticks", 60);
        spectatorOnDeath = cfg.getBoolean("main.spectator-on-death", true);
        detectHrmRevive = cfg.getBoolean("main.detect-hrm-revive", true);
        deathMode = resolveDeathMode(cfg.getString("main.death-mode", MODE_HYBRID));
        hybridTimeoutSeconds = cfg.getInt("main.hybrid-timeout-seconds", 300);
        hybridBossBar = cfg.getBoolean("main.hybrid-bossbar", true);
        hybridBossBarColor = parseBossBarColor(cfg.getString("main.hybrid-bossbar-color", "RED"));
        tabLivesFooter = cfg.getBoolean("main.tab-lives-footer", true);
        welcomeMessage = cfg.getBoolean("main.welcome-message", true);
        joinStatusMessage = cfg.getBoolean("main.join-status-message", false);
        reviveCooldownSeconds = cfg.getInt("lives.revive-cooldown-seconds", 30);
        extraLifeEnabled = cfg.getBoolean("extra-life.enabled", true);
        hardcoreHearts = cfg.getBoolean("hardcore-hearts", true);
        limboOpSecurityEnabled = cfg.getBoolean("limbo-op-security-check", true);
        limboTrustedAdmins = ConcurrentHashMap.newKeySet();
        for (String entry : cfg.getStringList("limbo-trusted-admins")) {
            String trimmed = entry.trim();
            limboTrustedAdmins.add(trimmed.toLowerCase());
        }

        adminLogAllowAll = cfg.getBoolean("admin-log.allow-all-players", false);
        adminLogTrustedViewers = ConcurrentHashMap.newKeySet();
        for (String entry : cfg.getStringList("admin-log.trusted-viewers")) {
            String trimmed = entry.trim();
            adminLogTrustedViewers.add(trimmed.toLowerCase());
        }

        for (World world : getServer().getWorlds()) {
            boolean original = originalWorldHardcore.getOrDefault(world.getName(), false);
            world.setHardcore(hardcoreHearts || original);
        }

        hrmEnabled = cfg.getBoolean("hrm.enabled", true);
        hrmDropHeads = cfg.getBoolean("hrm.drop-heads", true);
        hrmDeathLocationMsg = cfg.getBoolean("hrm.death-location-message", true);
        hrmStructureRevive = cfg.getBoolean("hrm.structure-revive", true);
        hrmLeaveStructureBase = cfg.getBoolean("hrm.leave-structure-base", true);
        hrmHeadEffects = cfg.getBoolean("hrm.head-wearing-effects", true);
        hrmDeathSound = cfg.getBoolean("hrm.death-sound", true);
        hrmReviveSound = cfg.getBoolean("hrm.revive-sound", true);
        hrmReviveSkullRecipe = cfg.getBoolean("hrm.revive-skull-recipe", true);
        hrmHeadPlaceAsBlock = cfg.getBoolean("hrm.head-place-as-block", true);
        hrmHeadNoDespawn = cfg.getBoolean("hrm.head-no-despawn", true);
        hrmHeadFireproof = cfg.getBoolean("hrm.head-fireproof", true);

        if (isLimboServer) {
            loadLimboSpawn();
        }

        MessageUtil.loadMessages(cfg);

        if (mainServerListener != null) {
            mainServerListener.refreshConfigCache();
            // If the boss bar was turned off via reload, clear any bars still showing
            if (!hybridBossBar) {
                mainServerListener.shutdownHybridState();
            }
        }
        if (limboServerListener != null) {
            limboServerListener.refreshLimboSpawnCache();
        }

        // Refresh DLC (RevivalPlus) blocktags/rules/timers too, so /psadmin reload picks
        // up hrm.* edits without a restart. RPStatic.CLIENT is only set once the DLC
        // has been enabled, hence the guard (first load happens before that).
        if (org.ssoggy.ssoggysouls.hrm.dlc.util.RPStatic.CLIENT != null) {
            org.ssoggy.ssoggysouls.hrm.dlc.util.RPConfig.init();
        }
    }

    private String resolveDeathMode(String configuredMode) {
        String normalizedMode = normalizeConfigValue(configuredMode);
        if (normalizedMode.isEmpty()) {
            normalizedMode = MODE_HYBRID;
        }

        if (isSingleServerMode()) {
            if (!MODE_SPECTATOR.equals(normalizedMode)) {
                getLogger().log(Level.INFO,
                        "SQLite single-server mode only supports spectator death mode; using spectator instead of {0}.",
                        normalizedMode);
            }
            return MODE_SPECTATOR;
        }

        return normalizedMode;
    }

    private static String normalizeConfigValue(String value) {
        if (value == null) {
            return "";
        }
        return value.trim().toLowerCase(Locale.ROOT);
    }

    private static boolean isSqliteDatabaseType(String type) {
        return DATABASE_SQLITE.equals(type) || "local".equals(type);
    }

    private long loadGracePeriod(FileConfiguration cfg) {
        String gracePeriodStr = cfg.getString("lives.grace-period");
        if (gracePeriodStr != null) {
            long millis = TimeUtil.parseTimeToMillis(gracePeriodStr);
            if (millis >= 0) {
                return millis;
            }
            getLogger().log(Level.WARNING, "Invalid grace-period format: {0}. Treating as disabled (0).", gracePeriodStr);
        }

        // Fall back to old format (hours as integer) for backward compatibility
        int hours = cfg.getInt("lives.grace-period-hours", -1);
        if (hours >= 0) {
            return hours * 3600_000L;
        }

        // No grace configured: disabled (matches the shipped config default "0")
        return 0L;
    }

    private void loadLimboSpawn() {
        FileConfiguration cfg = getConfig();
        String worldName = cfg.getString("limbo.spawn.world", DEFAULT_WORLD);

        if (worldName == null) {
            worldName = DEFAULT_WORLD;
        }

        final String resolvedWorldName = worldName;
        World world = Bukkit.getWorld(resolvedWorldName);

        if (world == null) { // world not loaded yet, defer
            Bukkit.getScheduler().runTaskLater(this, () -> {
                World limboWorld = Bukkit.getWorld(resolvedWorldName);
                if (limboWorld != null) {
                    limboSpawn = buildSpawnLocation(limboWorld, cfg);
                    debug("Limbo spawn loaded: " + limboSpawn);
                } else {
                    getLogger().log(Level.WARNING, "Limbo spawn world ''{0}'' not found!", resolvedWorldName);
                }
            }, 20L);
        } else {
            limboSpawn = buildSpawnLocation(world, cfg);
        }
    }

    private Location buildSpawnLocation(World world, FileConfiguration cfg) {
        return new Location(world,
                cfg.getDouble(CFG_SPAWN_X, 0.5),
                cfg.getDouble(CFG_SPAWN_Y, 65.0),
                cfg.getDouble(CFG_SPAWN_Z, 0.5),
                (float) cfg.getDouble(CFG_SPAWN_YAW, 0.0),
                (float) cfg.getDouble(CFG_SPAWN_PITCH, 0.0));
    }

    public void saveLimboSpawn(Location loc) {
        this.limboSpawn = loc;
        FileConfiguration cfg = getConfig();
        World world = loc.getWorld();
        cfg.set("limbo.spawn.world", world != null ? world.getName() : DEFAULT_WORLD);
        cfg.set(CFG_SPAWN_X, loc.getX());
        cfg.set(CFG_SPAWN_Y, loc.getY());
        cfg.set(CFG_SPAWN_Z, loc.getZ());
        cfg.set(CFG_SPAWN_YAW, (double) loc.getYaw());
        cfg.set(CFG_SPAWN_PITCH, (double) loc.getPitch());
        saveConfig();

        // Refresh cached limbo spawn in listener
        if (limboServerListener != null) {
            limboServerListener.refreshLimboSpawnCache();
        }
    }

    @EventHandler
    public void onWorldLoad(WorldLoadEvent event) {
        World world = event.getWorld();
        originalWorldHardcore.putIfAbsent(world.getName(), world.isHardcore());
        if (hardcoreHearts) {
            world.setHardcore(true);
        }
    }

    @Override
    public void debug(String message) {
        if (debugMode && getLogger().isLoggable(Level.INFO)) {
            getLogger().log(Level.INFO, "[DEBUG] {0}", message);
        }
    }

    @Override
    public boolean isDebugMode() {
        return debugMode;
    }

    /** Toggles debug logging and persists it to config.yml (used by /psadmin debug). */
    public void setDebugMode(boolean enabled) {
        this.debugMode = enabled;
        getConfig().set("debug", enabled);
        saveConfig();
    }

    @Override
    public String getConfigString(String path, String defaultValue) {
        return getConfig().getString(path, defaultValue);
    }

    @Override
    public int getConfigInt(String path, int defaultValue) {
        return getConfig().getInt(path, defaultValue);
    }

    public static SSoggySouls getInstance() {
        return instance;
    }

    public DatabaseManager getDatabaseManager() {
        return databaseManager;
    }

    public String getDatabaseType() {
        return databaseType;
    }

    public boolean isSingleServerMode() {
        return isSqliteDatabaseType(databaseType);
    }

    public MainServerListener getMainServerListener() {
        return mainServerListener;
    }

    public HeadDropListener getHeadDropListener() {
        return headDropListener;
    }

    public LimboServerListener getLimboServerListener() {
        return limboServerListener;
    }

    public boolean isLimboServer() {
        return isLimboServer;
    }

    public String getMainServerName() {
        return mainServerName;
    }

    public String getLimboServerName() {
        return limboServerName;
    }

    @Override
    public int getDefaultLives() {
        return defaultLives;
    }

    public long getGracePeriodMillis() {
        return gracePeriodMillis;
    }

    public int getLivesOnRevive() {
        return livesOnRevive;
    }

    public int getMaxLives() {
        return maxLives;
    }

    public int getSendToLimboDelayTicks() {
        return sendToLimboDelayTicks;
    }

    public boolean isSpectatorOnDeath() {
        return spectatorOnDeath;
    }

    public boolean isWelcomeMessage() {
        return welcomeMessage;
    }

    public boolean isJoinStatusMessage() {
        return joinStatusMessage;
    }

    public boolean isDetectHrmRevive() {
        return detectHrmRevive;
    }

    public String getDeathMode() {
        return deathMode;
    }

    public int getHybridTimeoutSeconds() {
        return hybridTimeoutSeconds;
    }

    public boolean isHybridBossBarEnabled() {
        return hybridBossBar;
    }

    public org.bukkit.boss.BarColor getHybridBossBarColor() {
        return hybridBossBarColor;
    }

    private org.bukkit.boss.BarColor parseBossBarColor(String name) {
        if (name == null) return org.bukkit.boss.BarColor.RED;
        try {
            return org.bukkit.boss.BarColor.valueOf(name.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            getLogger().warning("main.hybrid-bossbar-color '" + name + "' is not a valid BarColor; falling back to RED");
            return org.bukkit.boss.BarColor.RED;
        }
    }

    public boolean isTabLivesFooterEnabled() {
        return tabLivesFooter;
    }

    public int getReviveCooldownSeconds() {
        return reviveCooldownSeconds;
    }

    public Location getLimboSpawn() {
        return limboSpawn;
    }



    public boolean isHrmEnabled() {
        return hrmEnabled;
    }

    public boolean isHrmDropHeads() {
        return hrmEnabled && hrmDropHeads;
    }

    public boolean isHrmDeathLocationMsg() {
        return hrmEnabled && hrmDeathLocationMsg;
    }

    public boolean isHrmStructureRevive() {
        return hrmEnabled && hrmStructureRevive;
    }

    public boolean isHrmLeaveStructureBase() {
        return hrmLeaveStructureBase;
    }

    public boolean isHrmDeathSound() {
        return hrmDeathSound;
    }

    public boolean isHrmReviveSound() {
        return hrmReviveSound;
    }

    public boolean isHrmHeadEffects() {
        return hrmEnabled && hrmHeadEffects;
    }

    public boolean isHrmReviveSkullRecipe() {
        return hrmEnabled && hrmReviveSkullRecipe;
    }

    public boolean isHrmHeadPlaceAsBlock() {
        return hrmHeadPlaceAsBlock;
    }

    public boolean isHrmHeadNoDespawn() {
        return hrmHeadNoDespawn;
    }

    public boolean isHrmHeadFireproof() {
        return hrmHeadFireproof;
    }

    public boolean isLimboOpSecurityEnabled() {
        return limboOpSecurityEnabled;
    }

    public Set<String> getLimboTrustedAdmins() {
        return Collections.unmodifiableSet(limboTrustedAdmins);
    }

    public boolean isAdminLogAllowAll() {
        return adminLogAllowAll;
    }

    public Set<String> getAdminLogTrustedViewers() {
        return Collections.unmodifiableSet(adminLogTrustedViewers);
    }

    public void removeDroppedHeads(UUID ownerUuid) {
        if (headDropListener != null) {
            headDropListener.removeDroppedHeads(ownerUuid);
        }
    }

    // checks if main and limbo are running same version, warns if not
    private void checkVersionCompatibility() {
        String currentVersion = getPluginMeta().getVersion();
        // Use different keys for main and limbo servers to properly track each
        String versionKey = isLimboServer ? "limbo_version" : "main_version";
        String otherVersionKey = isLimboServer ? "main_version" : "limbo_version";

        String storedVersion = databaseManager.getPluginVersion(versionKey);
        String otherServerVersion = databaseManager.getPluginVersion(otherVersionKey);

        // Always update our version in database (allows version changes to be detected
        // immediately)
        databaseManager.savePluginVersion(versionKey, currentVersion);

        if (storedVersion != null && !currentVersion.equals(storedVersion)) {
            getLogger().log(Level.INFO, "Plugin version updated from {0} to {1}",
                    new Object[] { storedVersion, currentVersion });
        } else if (storedVersion == null) {
            String serverRole = isLimboServer ? ROLE_LIMBO : ROLE_MAIN;
            getLogger().log(Level.INFO, "Plugin version {0} registered in database for {1} server.",
                    new Object[] { currentVersion, serverRole });
        }

        // Check if the other server (Main vs Limbo) has a different version
        if (otherServerVersion != null && !currentVersion.equals(otherServerVersion)) {
            String ourRole = isLimboServer ? ROLE_LIMBO : ROLE_MAIN;
            String otherRole = isLimboServer ? ROLE_MAIN : ROLE_LIMBO;
            getLogger().warning("╔════════════════════════════════════════╗");
            getLogger().warning("║  ⚠️  VERSION MISMATCH DETECTED!       ║");
            getLogger().warning("╠════════════════════════════════════════╣");
            getLogger().log(Level.WARNING, "║ {0} Server: {1}", new Object[] {
                    String.format("%-6s", ourRole), String.format("%-27s", currentVersion) });
            getLogger().log(Level.WARNING, "║ {0} Server: {1}", new Object[] {
                    String.format("%-6s", otherRole), String.format("%-27s", otherServerVersion) });
            getLogger().warning("║                                        ║");
            getLogger().warning("║ ENSURE both Main and Limbo servers    ║");
            getLogger().warning("║ run the SAME plugin version!          ║");
            getLogger().warning("║                                        ║");
            getLogger().warning("║ Mismatched versions may cause         ║");
            getLogger().warning("║ data corruption or unexpected issues! ║");
            getLogger().warning("╚════════════════════════════════════════╝");
        } else {
            debug("Version check passed: " + currentVersion);
        }
    }
}
