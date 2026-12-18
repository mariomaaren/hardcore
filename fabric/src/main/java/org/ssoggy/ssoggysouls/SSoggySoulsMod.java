package org.ssoggy.ssoggysouls;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;

import org.ssoggy.ssoggysouls.database.DatabaseInitializationException;
import org.ssoggy.ssoggysouls.database.DatabaseManager;
import org.ssoggy.ssoggysouls.database.MySQLManager;
import org.ssoggy.ssoggysouls.database.SQLiteManager;
import org.ssoggy.ssoggysouls.listener.LimboServerListener;
import org.ssoggy.ssoggysouls.listener.MainServerListener;
import org.ssoggy.ssoggysouls.command.CommandRegistration;
import org.ssoggy.ssoggysouls.util.MessageUtil;
import org.ssoggy.ssoggysouls.util.SentrySupport;
import org.ssoggy.ssoggysouls.hrm.HeadDropListener;
import org.ssoggy.ssoggysouls.hrm.RevivalStructureListener;
import org.ssoggy.ssoggysouls.hrm.ExtraLifeManager;
import org.ssoggy.ssoggysouls.hrm.ReviveSkullManager;
import org.ssoggy.ssoggysouls.hrm.HeadEffectsTask;
import org.ssoggy.ssoggysouls.hrm.dlc.listener.GhostModeEvents;
import org.ssoggy.ssoggysouls.hrm.dlc.listener.GhostBlockEvents;
import org.ssoggy.ssoggysouls.hrm.dlc.shared.DlcServices;
import org.ssoggy.ssoggysouls.util.ConfigManager;
import org.ssoggy.ssoggysouls.util.ServerTransferUtil;
import org.ssoggy.ssoggysouls.util.UpdateChecker;

/**
 * SSoggySouls Fabric Mod — main entrypoint.
 * <p>
 * This is the Fabric equivalent of the Bukkit {@code SSoggySouls extends JavaPlugin}.
 * It initializes on both dedicated servers and singleplayer (integrated server).
 */
public class SSoggySoulsMod implements ModInitializer, PluginContext {
    // Holds the periodic update-check scheduler so it is not garbage-collected
    private static java.util.concurrent.ScheduledExecutorService updateCheckerExecutor;

    public static final String MOD_ID = "ssoggysouls";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    private static final java.util.logging.Logger JUL_LOGGER = java.util.logging.Logger.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        SentrySupport.init(JUL_LOGGER, "ssoggysouls-fabric@" + FabricLoader.getInstance().getModContainer(MOD_ID)
                .map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("dev"));
        LOGGER.info("SSoggySouls Fabric is loading...");

        // Phase 2: Load Configs
        ConfigManager.load();
        MessageUtil.loadMessages();

        // Phase 2: Initialize database based on config
        String dbType = ConfigManager.getConfig().getDatabaseType();
        DatabaseManager databaseManager;
        if ("mysql".equalsIgnoreCase(dbType)) {
            databaseManager = new MySQLManager(this);
        } else {
            databaseManager = new SQLiteManager(this);
        }
        try {
            databaseManager.initialize();
        } catch (DatabaseInitializationException e) {
            LOGGER.error("Failed to initialize the SSoggySouls database (type: " + dbType + "). The mod cannot track lives without a database - check the database settings in the config (host, port, credentials, ssl-mode) and file permissions for SQLite.", e);
            throw new IllegalStateException("Failed to initialize SSoggySouls database (type: " + dbType + ")", e);
        }
        DlcServices.init(this);
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            SentrySupport.close();
            DlcServices.shutdown();
            databaseManager.shutdown(); // close the connection pool so SQLite WAL is checkpointed
        });

        // Phase 3: Register commands (Brigadier)
        CommandRegistration.register(this, databaseManager);

        // Phase 6: Register Proxy Payloads
        ServerTransferUtil.registerPayloads();

        if (FabricLoader.getInstance().getEnvironmentType() == net.fabricmc.api.EnvType.CLIENT) {
            LOGGER.info("Singleplayer environment detected! Disabling multiplayer proxy routing.");
            ConfigManager.getConfig().setLimboServer(false);
            ConfigManager.getConfig().setSendToLimboOnDeath(false);
        }

        // Warn early when proxy server names are blank (transfers would silently fail)

        if (!ConfigManager.getConfig().isSingleServerDatabase()) {

            String mainName = ConfigManager.getConfig().getMainServerName();

            String limboName = ConfigManager.getConfig().getLimboServerName();

            if (mainName == null || mainName.isBlank()) LOGGER.warn("mainServerName is blank - proxy transfers to the Main server will fail. Set it to the server name from your proxy config.");

            if (limboName == null || limboName.isBlank()) LOGGER.warn("limboServerName is blank - proxy transfers to the Limbo server will fail. Set it to the server name from your proxy config.");

        }


        if (ConfigManager.getConfig().isLimboServer()) {
            LOGGER.info("Starting in LIMBO server mode...");
            LimboServerListener.register(databaseManager);
        } else {
            LOGGER.info("Starting in MAIN server mode...");
            MainServerListener.register(databaseManager);

            // Phase 4: Init Built-in Hardcore Revive Features
            HeadDropListener.register();
            RevivalStructureListener.register(databaseManager);
            ExtraLifeManager.register(databaseManager);
            ReviveSkullManager.register(databaseManager);
            HeadEffectsTask.register();

            // Phase 5: Initialize RevivalPlus DLC core
            GhostModeEvents.register(databaseManager);
            GhostBlockEvents.register(databaseManager);
        }

        // Route DLC (RevivalPlus) shared-code messages through the configurable message map
        org.ssoggy.ssoggysouls.hrm.dlc.shared.DlcMessages.setProvider(
                (key, args) -> org.ssoggy.ssoggysouls.util.MessageUtil.getRawString(key, args));

        if (ConfigManager.getConfig().isCheckForUpdates()) {
            // Startup check + re-check every 6h so long-running servers learn about new
            // releases without a restart. Daemon thread dies with the JVM.
            updateCheckerExecutor = java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "SSoggySouls-UpdateChecker");
                t.setDaemon(true);
                return t;
            });
            updateCheckerExecutor.scheduleAtFixedRate(() -> new UpdateChecker().checkForUpdates(),
                    0L, 6L, java.util.concurrent.TimeUnit.HOURS);
        }
        // In-game update notice for OPs on join (console banner is easy to miss)
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                UpdateChecker.notifyPlayerIfUpdateAvailable(handler.getPlayer()));
        LOGGER.info("SSoggySouls Fabric loaded successfully!");
    }

    @Override
    public File getDataFolder() {
        File dir = FabricLoader.getInstance().getConfigDir().resolve(MOD_ID).toFile();
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return dir;
    }

    @Override
    public java.util.logging.Logger getLogger() {
        return JUL_LOGGER;
    }

    @Override
    public int getDefaultLives() {
        return ConfigManager.getConfig().getDefaultLives();
    }

    @Override
    public boolean isDebugMode() {
        return ConfigManager.getConfig().isDebug();
    }

    @Override
    public void debug(String message) {
        if (isDebugMode()) {
            LOGGER.info("[DEBUG] {}", message);
        }
    }

    @Override
    public String getConfigString(String path, String defaultValue) {
        // Delegate to ConfigManager for Fabric config values
        return ConfigManager.getConfig().getConfigString(path, defaultValue);
    }

    @Override
    public int getConfigInt(String path, int defaultValue) {
        return ConfigManager.getConfig().getConfigInt(path, defaultValue);
    }
}
