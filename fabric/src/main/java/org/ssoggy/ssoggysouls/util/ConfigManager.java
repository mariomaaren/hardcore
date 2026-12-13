package org.ssoggy.ssoggysouls.util;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.annotations.SerializedName;
import net.fabricmc.loader.api.FabricLoader;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;

public class ConfigManager {

    private ConfigManager() {
        // Utility class
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static ModConfig config;
    private static final File CONFIG_FILE = new File(FabricLoader.getInstance().getConfigDir().toFile(), "ssoggysouls.json");

    public static void load() {
        if (CONFIG_FILE.exists()) {
            try (FileReader reader = new FileReader(CONFIG_FILE)) {
                config = GSON.fromJson(reader, ModConfig.class);
                if (config == null) {
                    // Empty file
                    config = new ModConfig();
                } else {
                    config.mergeDefaultMessages();
                    config.validateLives();
                }
            } catch (IOException | com.google.gson.JsonParseException e) {
                // Fall back to defaults in memory but leave the user's (possibly broken) file
                // untouched so their settings can be fixed rather than silently overwritten.
                org.ssoggy.ssoggysouls.SSoggySoulsMod.LOGGER.error("Failed to load config file, using defaults", e);
                config = new ModConfig();
            }
        } else {
            config = new ModConfig();
            config.validateLives();
            save();
            org.ssoggy.ssoggysouls.SSoggySoulsMod.LOGGER.info("""
                    
                    ===============================================================
                                           SSOGGY SOULS
                    ===============================================================
                     The mod is using SQLite (single-server mode) by default.
                     
                     If you are setting up a Dual-Server Network (Main + Limbo),
                     you MUST stop the server, open ssoggysouls.json, and change the
                     'databaseType' to 'mysql', then fill in your DB details.
                     
                     If you are using a single server, you can ignore this message.
                    ===============================================================
                    """);
        }
    }

    public static void save() {
        try (FileWriter writer = new FileWriter(CONFIG_FILE)) {
            GSON.toJson(config, writer);
        } catch (IOException e) {
            org.ssoggy.ssoggysouls.SSoggySoulsMod.LOGGER.error("Failed to save config file", e);
        }
    }

    public static ModConfig getConfig() {
        if (config == null) load();
        return config;
    }

    public static long parseGracePeriod(String input) {
        if (input == null || input.equals("0") || input.isEmpty() || input.length() > 64) {
            return 0;
        }
        long millis = TimeUtil.parseTimeToMillis(input);
        return millis < 0 ? 0 : millis;
    }

    public static class ModConfig {
        // --- Core Lives System ---
        private int defaultLives = 2; // matches config.yml lives.default and the README
        private int onReviveLives = 1;
        private int maxLives = 5;
        private String gracePeriod = "0"; // e.g., "24h"
        private int reviveCooldownSeconds = 30;
        private boolean welcomeMessage = true; // main.welcome-message
        private boolean joinStatusMessage = false; // main.join-status-message

        // --- Database & Proxy (Multiplayer) ---
        private boolean isLimboServer = false;
        private String mainServerName = "main";
        private String limboServerName = "limbo";
        private boolean sendToLimboOnDeath = false;
        private String limboSpawnWorld = "minecraft:overworld";
        private double limboSpawnX = 0;
        private double limboSpawnY = 100;
        private double limboSpawnZ = 0;
        private float limboSpawnYaw = 0;
        private float limboSpawnPitch = 0;

        // --- Security ---
        private boolean limboOpSecurityCheck = true;
        private java.util.List<String> limboTrustedAdmins = new java.util.ArrayList<>();
        private java.util.List<String> limboAllowedCommands = new java.util.ArrayList<>(); // limbo.allowed-commands
        private int limboReminderIntervalSeconds = 15; // limbo.reminder-interval-seconds

        // --- Database Connection ---
        private String databaseType = "sqlite"; // "sqlite" or "mysql"
        private String databaseHost = "localhost";
        private int databasePort = 3306;
        private String databaseName = "minecraft";
        private String databaseUsername = "minecraft";
        private String databasePassword = "";
        private String databaseTableName = "hardcore_players";
        private int databasePoolSize = 5;

        // --- HRM (Revival) Features ---
        private boolean hrmEnabled = true;
        private boolean dropHeads = true;
        private boolean headPlaceAsBlock = true;
        private boolean headNoDespawn = true;
        private boolean headFireproof = true;
        private boolean headWearingEffects = true;
        private boolean ritualLightningStrike = true;
        private boolean ritualTotemEffect = true;
        private boolean leaveStructureBase = true;
        private boolean deathSound = true;
        private boolean deathLocationMessage = true;
        private boolean reviveSound = true;

        // --- DLC / Ghost Mode ---
        private boolean loseInventory = false;
        private boolean ghostModeParticles = false;
        @com.google.gson.annotations.SerializedName("spectatorHeadrestrictRadius")
        private int spectatorHeadRestrictRadius = 16;
        private boolean restrictMenuAccess = true;
        private boolean creativePlayersDropHeads = false;
        private boolean headBurnsInLava = false;
        private int trustedObituaryAfter = 60;
        private int friendsObituaryAfter = 600;
        private int publicObituaryAfter = 3600;
        private int reviveResistanceTicks = 100;
        private int reviveGlowingTicks = 100;

        // --- Messages ---
        private String messagePrefix = "§8[§4☠§8] §r";
        private java.util.Map<String, String> messages = new java.util.HashMap<>();

        /** Adds default messages missing from an older config file, keeping configured ones. */
                /** Logs warnings and clamps nonsensical lives settings. */
        void validateLives() {
            if (defaultLives < 0) {
                org.ssoggy.ssoggysouls.SSoggySoulsMod.LOGGER.warn("defaultLives is negative (" + defaultLives + "); treating as 0.");
                defaultLives = 0;
            }
            if (onReviveLives < 0) {
                org.ssoggy.ssoggysouls.SSoggySoulsMod.LOGGER.warn("onReviveLives is negative (" + onReviveLives + "); treating as 0.");
                onReviveLives = 0;
            }
            if (maxLives < 1) {
                org.ssoggy.ssoggysouls.SSoggySoulsMod.LOGGER.warn("maxLives is " + maxLives + " (must be at least 1); using 1.");
                maxLives = 1;
            }
            if (defaultLives > maxLives) {
                org.ssoggy.ssoggysouls.SSoggySoulsMod.LOGGER.warn("defaultLives (" + defaultLives + ") exceeds maxLives (" + maxLives + "); new players will start capped.");
            }
        }

        void mergeDefaultMessages() {
            if (messages == null) {
                messages = new java.util.HashMap<>();
            }
            new ModConfig().messages.forEach(messages::putIfAbsent);
        }

        // --- Structure Block Tags ---
        @SerializedName("soulSandBlocktag")
        private java.util.List<String> soulSandBlockTag = new java.util.ArrayList<>(java.util.Arrays.asList("SOUL_SAND", "SOUL_SOIL"));
        @SerializedName("flowerBlocktag")
        private java.util.List<String> flowerBlockTag = new java.util.ArrayList<>(java.util.Arrays.asList("WITHER_ROSE"));
        @SerializedName("oreBlocktag")
        private java.util.List<String> oreBlockTag = new java.util.ArrayList<>(java.util.Arrays.asList("BEACON", "GOLD_BLOCK", "IRON_BLOCK", "DIAMOND_BLOCK", "EMERALD_BLOCK", "NETHERITE_BLOCK"));
        @SerializedName("fenceBlocktag")
        private java.util.List<String> fenceBlockTag = new java.util.ArrayList<>(java.util.Arrays.asList("OAK_FENCE", "SPRUCE_FENCE", "BIRCH_FENCE", "JUNGLE_FENCE", "ACACIA_FENCE", "DARK_OAK_FENCE", "MANGROVE_FENCE", "CHERRY_FENCE", "BAMBOO_FENCE", "CRIMSON_FENCE", "WARPED_FENCE", "NETHER_BRICK_FENCE"));
        @SerializedName("stairBlocktag")
        private java.util.List<String> stairBlockTag = new java.util.ArrayList<>(java.util.Arrays.asList("OAK_STAIRS", "SPRUCE_STAIRS", "BIRCH_STAIRS", "JUNGLE_STAIRS", "ACACIA_STAIRS", "DARK_OAK_STAIRS", "MANGROVE_STAIRS", "CHERRY_STAIRS", "BAMBOO_STAIRS", "CRIMSON_STAIRS", "WARPED_STAIRS", "STONE_STAIRS", "COBBLESTONE_STAIRS", "BRICK_STAIRS", "NETHER_BRICK_STAIRS", "QUARTZ_STAIRS", "SANDSTONE_STAIRS", "RED_SANDSTONE_STAIRS", "PRISMARINE_STAIRS", "PURPUR_STAIRS", "BLACKSTONE_STAIRS", "POLISHED_BLACKSTONE_STAIRS", "COBBLED_DEEPSLATE_STAIRS", "POLISHED_DEEPSLATE_STAIRS", "RED_NETHER_BRICK_STAIRS", "END_STONE_BRICK_STAIRS", "CUT_COPPER_STAIRS", "WAXED_CUT_COPPER_STAIRS"));

        // --- Debug ---
        private boolean debug = false;
        private boolean checkForUpdates = true;

        public ModConfig() {
            // Default messages
            messages.put("usage-revive", "§cUsage: /revive <player>");
            messages.put("usage-psetlives", "§cUsage: /psetlives <player> <lives>");
            messages.put("usage-psetlives-player", "§cUsage: /psetlives %player% <lives>");
            messages.put("usage-psadmin", "§cUsage: /psadmin <lives set|give|take <player> <n> | revive <player> | kill <player> | grace set|remove <player> [time] | confirm <overwrite|stack|cancel> | reset <player> | info <player> | reload | version | help | debug <on|off>");
            messages.put("usage-psadmin-debug", "§cUsage: /psadmin debug <on|off>");
            messages.put("admin-help-header", "§6§l══ SSoggySouls Admin ══");
            messages.put("admin-help-footer", "§6§l═══════════════════════");
            messages.put("admin-help-line", "§e%usage% §7- §f%desc%");
            messages.put("admin-help-lives-set", "Set lives");
            messages.put("admin-help-lives-give", "Add lives");
            messages.put("admin-help-lives-take", "Remove lives");
            messages.put("admin-help-grace-set", "Grant grace (e.g., 1h30m, 2h, 90m; a bare number means hours)");
            messages.put("admin-help-grace-remove", "Remove grace");
            messages.put("admin-help-confirm", "Confirm grace operation");
            messages.put("admin-help-kill", "Force-kill");
            messages.put("admin-help-revive", "Revive");
            messages.put("admin-help-reset", "Reset to defaults");
            messages.put("admin-help-info", "Detailed info");
            messages.put("admin-help-reload", "Reload config");
            messages.put("admin-help-version", "Show plugin version, mode and database type");
            messages.put("admin-help-debug", "Toggle debug logging");
            messages.put("admin-version", "§6SSoggySouls §ev%version% §7- mode: §e%mode% §7- database: §e%db% §7- debug: §e%debug%");
            messages.put("click-to-autofill", "§7Click to autofill");
            messages.put("admin-log-read-error", "§cCould not read the admin log. Check the server console.");
            messages.put("death-life-lost", "§cYou lost a life! §7Remaining: §e%lives%");
            messages.put("death-last-life", "§c§l⚠ FINAL WARNING! §cYou are on your last life. Be careful!");
            messages.put("revive-success", "§a§l✦ REVIVED! §aReturning to the world of the living...");
            messages.put("title-revived", "§a§l✦ REVIVED ✦");
            messages.put("reload-success", "§aConfiguration reloaded.");
            messages.put("admin-debug-status", "§eDebug mode is currently %state%");
            messages.put("admin-debug-on", "§aON");
            messages.put("admin-debug-off", "§cOFF");
            messages.put("admin-debug-toggled", "§eDebug mode %state%");
            messages.put("admin-already-dead", "§c%player% is already dead.");
            messages.put("admin-killed", "§c%player% §7has been force-killed.");
            messages.put("admin-grace-removed", "§aGrace period removed for §e%player%§a.");
            messages.put("admin-grace-invalid-time", "§cInvalid time format: %input%. Use e.g. 1h30m, 2h, 90m (a bare number means hours)");
            messages.put("admin-grace-set-duration", "§aGrace period set for §e%player%§a (%duration% from now).");
            messages.put("usage-psadmin-grace", "§cUsage: /psadmin grace <set|remove> <player> [time]");
            messages.put("usage-psadmin-grace-set", "§cUsage: /psadmin grace set <player> <time> (e.g., 1h30m, 2h, 90m; a bare number means hours)");
            messages.put("usage-psadmin-confirm", "§cUsage: /psadmin confirm <overwrite|stack|cancel>");
            messages.put("admin-grace-none", "§e%player% §7does not have an active grace period.");
            messages.put("admin-grace-active", "§e%player% §7already has an active grace period (§e%time_remaining% §7remaining).");
            messages.put("admin-grace-overwritten", "§aGrace period overwritten for §e%player%§a (%duration% from now).");
            messages.put("admin-grace-stacked", "§aGrace period stacked for §e%player%§a (total remaining: %total%).");
            messages.put("admin-grace-cancelled", "§7Grace period operation cancelled.");
            messages.put("admin-confirm-choose", "§7Choose an option:");
            messages.put("admin-confirm-overwrite", "  §a/psadmin confirm overwrite §7- Overwrite with new grace period");
            messages.put("admin-confirm-stack", "  §a/psadmin confirm stack §7- Stack (add time to existing)");
            messages.put("admin-confirm-cancel", "  §a/psadmin confirm cancel §7- Cancel the operation");
            messages.put("admin-confirm-none-pending", "§cNo pending grace confirmation found. Use /psadmin grace set first.");
            messages.put("admin-confirm-expired", "§cGrace confirmation expired. Please run /psadmin grace set again.");
            messages.put("admin-confirm-invalid-option", "§cInvalid option. Use: /psadmin confirm <overwrite|stack|cancel>");
            messages.put("confirm-overwrite-hint", "§7Overwrite with new grace period");
            messages.put("confirm-stack-hint", "§7Stack (add time to existing)");
            messages.put("confirm-cancel-hint", "§7Cancel the operation");
            messages.put("confirm-overwrite-label", "§a§lOverwrite");
            messages.put("confirm-stack-label", "§e§lStack");
            messages.put("confirm-cancel-label", "§c§lCancel");
            messages.put("admin-reset", "§a%player% §7reset to defaults (§e%lives% lives§7).");
            messages.put("admin-info-header", "§6§l══ Player Info ══");
            messages.put("admin-info-status", "§7Status: %status%");
            messages.put("admin-info-player", "§7Player: §f%player%");
            messages.put("admin-info-uuid", "§7UUID: §f%uuid%");
            messages.put("admin-info-uuid-copy-hint", "§7Click to copy UUID");
            messages.put("admin-info-lives", "§7Lives: §e%lives% §8(%deaths% deaths)");
            messages.put("admin-info-dead", "§4Dead");
            messages.put("admin-info-alive", "§aAlive");
            messages.put("admin-info-last-death", "§7Last death: %time%");
            messages.put("admin-info-never", "§7Never");
            messages.put("admin-info-online", "§7Online: %status%");
            messages.put("admin-info-offline", "§cOffline");
            messages.put("admin-info-gamemode", "§a%mode%");
            messages.put("admin-info-grace", "§7Grace: %status%");
            messages.put("admin-info-cooldown", "§7Revive protection: §e%time%§7 remaining.");
            messages.put("admin-grace-remaining", "§a%time% remaining");
            messages.put("admin-grace-disabled", "§7Disabled");
            messages.put("admin-grace-expired", "§7Expired");
            messages.put("admin-info-first-join", "§7First Join: §f%time%");
            messages.put("command-error-database", "§cUnable to process your request right now. Please try again.");
            messages.put("adminlog-empty", "§cNo admin logs found.");
            messages.put("adminlog-copy-hint", "Click to copy log entry");
            messages.put("adminlog-header", "--- Recent Admin Logs ---");
            messages.put("revive-broadcast", "§e%player% revived %target%!");
            messages.put("revive-not-dead", "§c%player% is not dead!");
            messages.put("skull-no-dead", "§7No dead players found.");
            messages.put("skull-already-revived", "§c%player% is no longer dead!");
            messages.put("skull-received-head", "§aReceived %player%'s head.");
            messages.put("skull-cannot-revive-dead", "§cYou cannot revive others while dead!");
            messages.put("skull-data-reloaded", "§ePlayer data reloaded. Try using the skull again.");
            messages.put("security-limbo-op-blocked", "§cSecurity Error: On the Limbo server, OP status cannot be used to execute this command.");
            messages.put("security-limbo-op-hint", "§7Either /deop yourself on Limbo, ask an administrator to add you to the trusted admins list, or have them grant you the bypass permission §e(ssoggysouls.bypass-limbo-op-security)§7.");
            messages.put("death-location-prefix", "§7You died at ");
            messages.put("death-location-in", " §7in %world%");
            messages.put("security-limbo-op-either", "§7Either ");
            messages.put("security-limbo-op-mid", "§7 yourself on Limbo, ask an administrator to add you to the whitelist, or have them grant you the bypass permission (");
            messages.put("security-limbo-op-end", "§7).");
            messages.put("security-limbo-op-deop-hint", "Click to prepare /deop");
            messages.put("security-limbo-op-perm-hint", "Click to copy permission node");
            messages.put("copy-coords-hint", "Click to copy coordinates");
            messages.put("update-available", "§e§lSSoggySouls update available: §av%version% §7(current: §f%current%§7)");
            messages.put("update-download", "§7Download: §b§nhttps://modrinth.com/project/Pb03qu6T");
            messages.put("update-download-hint", "Click to open the Modrinth page");
            messages.put("deathlist-prefix", "[RevivalPlus] ");
            messages.put("deathlist-died-at", " has died at ");
            messages.put("deathlist-in-the", " in the ");
            messages.put("deathlist-age", " (%age%)");
            messages.put("deathlist-hint-status", "Click to check player status");
            messages.put("spectate-started", "Started spectating %player%");
            messages.put("ghost-leash-warning", "You may not travel that far away from your death location");
            messages.put("head-carried-by", "%player% is currently carrying your playerhead...");
            messages.put("head-placed-down", "Your head has been placed down.");
            messages.put("head-lore-fallen", "§4§oA fallen player's head");
            messages.put("head-lore-place", "§7Place on a revival structure to revive");
            messages.put("head-lore-revive", "§7Used to revive this player");
            messages.put("skull-item-lore-desc", "§4§oA mysterious skull imbued with revival power");
            messages.put("skull-item-lore-use", "§7Right-click to select a dead player's head");
            messages.put("extralife-lore-use", "§7Right-click to gain §a+1 Life");
            messages.put("extralife-name", "§a§lExtra Life");
            messages.put("skull-item-name", "§d§lRevive Skull");
            messages.put("head-item-name", "§e%player%'s Head");
            messages.put("extralife-lore-consumed", "§8§oConsumed on use");
            messages.put("skull-menu-title", "§5§lRevive - Select Player");
            messages.put("skull-menu-status", "§7Status: §4Dead");
            messages.put("skull-menu-died", "§7Died: §8%time%");
            messages.put("skull-menu-click", "§eClick to receive their head");
            messages.put("trust-usage", "Please use /trust <action> [player]");
            messages.put("trust-self", "You cannot target yourself");
            messages.put("trust-already-blocked", "You already blocked %target%");
            messages.put("trust-blocked", "You have blocked %target%");
            messages.put("trust-none", "You have no relations with %target%");
            messages.put("trust-revoked", "You no longer trust %target%");
            messages.put("trust-already", "You have already entrusted %target%");
            messages.put("trust-blocked-you", "Player has you blocked.");
            messages.put("trust-friends", "You are now friends with %target%");
            messages.put("trust-friends-target", "You are now friends with %player%");
            messages.put("trust-granted", "You have now entrusted %target%");
            messages.put("trust-list-header", "--- Trust List ---");
            messages.put("trust-list-empty", "Your trust list is empty.");
            messages.put("trust-list-entry", "- %player%: %relation%");
            messages.put("trust-players-only", "This command can only be run by a player.");
            messages.put("trust-player-not-found", "Player not found: %player%");
            messages.put("deathlist-empty", "There are no public deaths currently.");
            messages.put("deathlist-header", "Here is a list of all the current public deaths");
            messages.put("deathlist-header-target", "Deaths of %player%");
            messages.put("ghostmode-console-usage", "Please use /ghostmode <player> from console.");
            messages.put("ghostmode-not-found", "Online player not found: %player%");
            messages.put("ghostmode-updated", "Updated %player% gamemode to GhostMode!");
            messages.put("config-reloaded", "Reloaded SSoggySouls config.");
            messages.put("config-unknown-group", "Unknown config group: %group%");
            messages.put("config-unknown-gamerule", "Unknown gamerule: %key%");
            messages.put("config-unknown-timer", "Unknown timer: %key%");
            messages.put("config-unknown-structure", "Unknown structure block tag: %key%");
            messages.put("config-invalid-block", "Invalid block id.");
            messages.put("config-edit-usage", "Use add, remove, or reset.");
            messages.put("config-set", "Set %key% to %value%");
            messages.put("config-value", "%key%: %value%");
            messages.put("config-updated", "Updated %key%: %values%");
            messages.put("config-timer-not-number", "[RevivalPlus] Timer value must be a number. Click to fix: ");
            messages.put("config-missing-args", "Please use ");
            messages.put("revivalconfig-prefix", "[RevivalPlus] ");
            messages.put("revivalconfig-usage", "/revivalconfig <structure|gamerule|timer|reload>");
            messages.put("grace-remaining", "§eYou are protected for §a%time_remaining%");
            messages.put("first-join-welcome", "§6Welcome, §e%player%§6! §7You start with §c%lives% lives§7. Type §e/pstatus §7to check your status.");
            messages.put("admin-players-only", "§cThis command can only be run by a player.");
            messages.put("status-self", "§7You have §e%lives% §7lives remaining §8(%deaths% deaths).");
            messages.put("status-self-cooldown", "§bRevive protection: §e%time%§b remaining.");
            messages.put("status-not-found", "§cPlayer §e%player% §cnot found.");
            messages.put("status-other-dead", "§e%player% §cis dead §8(died %time%, %deaths% deaths total)§7. §8(/revive %player%)");
            messages.put("status-self-dead", "§cYou are currently dead §8(%deaths% deaths total)&7. Ask an admin to §e/revive §7you.");
            messages.put("status-self-grace", "§7You have §e%lives% §7lives §8(%deaths% deaths)&7. §bGrace period: §e%time_remaining%§b remaining.");
            messages.put("status-other-grace", "§e%player% §7has §e%lives% §7lives §8(%deaths% deaths)&7. §bGrace period: §e%time_remaining%§b remaining.");
            messages.put("status-other-alive", "§e%player% §7has §e%lives% §7lives §8(%deaths% deaths).");
            messages.put("revive-not-found", "§cPlayer §e%player% §cnot found.");
            messages.put("revive-already-alive", "§e%player% §cis already alive.");
            messages.put("admin-revive-success", "§aSuccessfully revived §e%player%§a.");
            messages.put("revive-from-limbo", "§a%player% §7has been revived and will return from Limbo shortly.");
            messages.put("extra-life-dead", "§cYou cannot use an Extra Life while dead!");
            messages.put("extra-life-at-max", "§cYou are already at the maximum number of lives!");
            messages.put("extra-life-gained", "§aYou gained an extra life! You now have §e%lives% §alives.");
            messages.put("ghost-mode-active", "§7You are a ghost!");
            messages.put("death-sending-to-limbo", "§cYou have died! Sending to Limbo...");
            messages.put("death-now-ghost", "§cYou have died! You are now a ghost.");
            messages.put("limbo-welcome-visitor", "§eWelcome to Limbo as a visitor!");
            messages.put("limbo-welcome-dead", "§4§l═══════════════════\n§c§l    ☠ L I M B O ☠\n§4§l═══════════════════\n§7You are dead. Your teammates can\n§7revive you using the §erevival ritual§7,\n§7or an admin with §e/psadmin revive <player>§7.\n§7You will be sent back automatically.\n§4§l═══════════════════");
            messages.put("limbo-cannot-leave", "§cYou are trapped in Limbo. Only revival can free you.");
            messages.put("limbo-reminder", "§c§l☠ §cYou are dead — waiting for a revive... §7(ritual or §e/psadmin revive§7)");
            messages.put("title-life-lost", "§c§l☠ LIFE LOST ☠ §7(§e%lives% §7left)");
            messages.put("title-last-life", "§c§l⚠ FINAL WARNING ⚠ §7(§clast life§7)");
            messages.put("title-final-death", "§4§l☠ YOU HAVE FALLEN ☠");
            messages.put("death-cooldown", "§aRevive protection active! §7No life lost.");
            messages.put("limbo-visit-going", "§7Traveling to Limbo...");
            messages.put("limbo-visit-already-dead", "§cYou are already dead! You'll be sent to Limbo automatically.");
            messages.put("limbo-visit-single-server", "§cThis server has no Limbo to visit (single-server mode).");
            messages.put("limbo-leaving", "§7Returning to the main world...");
            messages.put("limbo-spawn-set", "§aLimbo spawn set to your current location.");
            messages.put("not-limbo-server", "§cThis command can only be used on the Limbo server.");
            messages.put("limbo-not-in-limbo", "§cYou are not on the Limbo server.");
            messages.put("revival-structure-incomplete", "§cThe revival structure is incomplete! §7Ore block, fence on top, soul sand corners, stair edges, flowers, then the head.");
            messages.put("revival-structure-missing", "§cMissing: §e%parts%");
            messages.put("admin-setlives-success", "§aSet §e%player%§a's lives to §e%lives%§a.");
        }

        // Getters
        public int getDefaultLives() { return defaultLives; }
        public int getOnReviveLives() { return onReviveLives; }
        public int getMaxLives() { return maxLives; }
        public String getGracePeriod() { return gracePeriod; }
        public int getReviveCooldownSeconds() { return reviveCooldownSeconds; }
        public boolean isWelcomeMessage() { return welcomeMessage; }
        public boolean isJoinStatusMessage() { return joinStatusMessage; }
        public boolean isLimboServer() { return !isSingleServerDatabase() && isLimboServer; }
        public String getMainServerName() { return mainServerName; }
        public String getLimboServerName() { return limboServerName; }
        public boolean isSendToLimboOnDeath() { return !isSingleServerDatabase() && sendToLimboOnDeath; }
        public String getLimboSpawnWorld() { return limboSpawnWorld; }
        public double getLimboSpawnX() { return limboSpawnX; }
        public double getLimboSpawnY() { return limboSpawnY; }
        public double getLimboSpawnZ() { return limboSpawnZ; }
        public float getLimboSpawnYaw() { return limboSpawnYaw; }
        public float getLimboSpawnPitch() { return limboSpawnPitch; }
        public boolean isLimboOpSecurityCheck() { return limboOpSecurityCheck; }
        public java.util.List<String> getLimboTrustedAdmins() { return limboTrustedAdmins; }
        public java.util.List<String> getLimboAllowedCommands() { return limboAllowedCommands; }
        public int getLimboReminderIntervalSeconds() { return limboReminderIntervalSeconds; }
        public String getDatabaseType() { return databaseType; }
        public String getDatabaseHost() { return databaseHost; }
        public int getDatabasePort() { return databasePort; }
        public String getDatabaseName() { return databaseName; }
        public String getDatabaseUsername() { return databaseUsername; }
        public String getDatabasePassword() { return databasePassword; }
        public String getDatabaseTableName() { return databaseTableName; }
        public int getDatabasePoolSize() { return databasePoolSize; }
        public boolean isHrmEnabled() { return hrmEnabled; }
        public boolean isDropHeads() { return dropHeads; }
        public boolean isHeadPlaceAsBlock() { return headPlaceAsBlock; }
        public boolean isHeadNoDespawn() { return headNoDespawn; }
        public boolean isHeadFireproof() { return headFireproof; }
        public boolean isHeadWearingEffects() { return headWearingEffects; }
        public boolean isRitualLightningStrike() { return ritualLightningStrike; }
        public boolean isRitualTotemEffect() { return ritualTotemEffect; }
        public boolean isLeaveStructureBase() { return leaveStructureBase; }
        public boolean isDeathSound() { return deathSound; }
        public void setDeathSound(boolean sound) { deathSound = sound; }
        public boolean isDeathLocationMessage() { return deathLocationMessage; }
        public boolean isReviveSound() { return reviveSound; }
        public void setReviveSound(boolean sound) { reviveSound = sound; }
        public boolean isLoseInventory() { return loseInventory; }
        public boolean isGhostModeParticles() { return ghostModeParticles; }
        public int getSpectatorHeadRestrictRadius() { return spectatorHeadRestrictRadius; }
        public boolean isRestrictMenuAccess() { return restrictMenuAccess; }
        public boolean isCreativePlayersDropHeads() { return creativePlayersDropHeads; }
        public boolean isHeadBurnsInLava() { return headBurnsInLava; }
        public int getTrustedObituaryAfter() { return trustedObituaryAfter; }
        public int getFriendsObituaryAfter() { return friendsObituaryAfter; }
        public int getPublicObituaryAfter() { return publicObituaryAfter; }
        public int getReviveResistanceTicks() { return reviveResistanceTicks; }
        public int getReviveGlowingTicks() { return reviveGlowingTicks; }
        public String getMessagePrefix() { return messagePrefix; }
        public java.util.Map<String, String> getMessages() { return messages; }
        public java.util.List<String> getSoulSandBlockTag() { return soulSandBlockTag; }
        public java.util.List<String> getFlowerBlockTag() { return flowerBlockTag; }
        public java.util.List<String> getOreBlockTag() { return oreBlockTag; }
        public java.util.List<String> getFenceBlockTag() { return fenceBlockTag; }
        public java.util.List<String> getStairBlockTag() { return stairBlockTag; }
        public boolean isDebug() { return debug; }
        public boolean isCheckForUpdates() { return checkForUpdates; }

        public boolean isSingleServerDatabase() {
            return isSqliteDatabaseType(databaseType);
        }

        private static boolean isSqliteDatabaseType(String type) {
            if (type == null) {
                return true;
            }
            String normalized = type.trim();
            return normalized.isEmpty()
                    || "sqlite".equalsIgnoreCase(normalized)
                    || "local".equalsIgnoreCase(normalized);
        }

        /**
         * Bridge method for PluginContext compatibility.
         * Maps dot-path keys (e.g. "database.host") to Gson-deserialized fields.
         */
        public String getConfigString(String path, String defaultValue) {
            return switch (path) {
                case "database.host" -> databaseHost;
                case "database.name" -> databaseName;
                case "database.username" -> databaseUsername;
                case "database.password" -> databasePassword;
                case "database.table-name" -> databaseTableName;
                case "database.type" -> databaseType;
                default -> defaultValue;
            };
        }

        /**
         * Bridge method for PluginContext compatibility.
         * Maps dot-path keys (e.g. "database.port") to Gson-deserialized fields.
         */
        public int getConfigInt(String path, int defaultValue) {
            return switch (path) {
                case "database.port" -> databasePort;
                case "database.pool-size" -> databasePoolSize;
                default -> defaultValue;
            };
        }

        // Setters for ModMenu / Initialization
        public void setLimboServer(boolean limboServer) { isLimboServer = limboServer; }
        public void setSendToLimboOnDeath(boolean send) { sendToLimboOnDeath = send; }
        public void setDefaultLives(int lives) { defaultLives = lives; }
        public void setOnReviveLives(int lives) { onReviveLives = lives; }
        public void setMaxLives(int max) { maxLives = max; }
        public void setGracePeriod(String period) { gracePeriod = period; }
        public void setReviveCooldownSeconds(int seconds) { reviveCooldownSeconds = seconds; }
        public void setMainServerName(String name) { mainServerName = name; }
        public void setLimboServerName(String name) { limboServerName = name; }
        public void setLimboSpawnWorld(String world) { limboSpawnWorld = world; }
        public void setLimboSpawnX(double x) { limboSpawnX = x; }
        public void setLimboSpawnY(double y) { limboSpawnY = y; }
        public void setLimboSpawnZ(double z) { limboSpawnZ = z; }
        public void setLimboSpawnYaw(float yaw) { limboSpawnYaw = yaw; }
        public void setLimboSpawnPitch(float pitch) { limboSpawnPitch = pitch; }
        public void setLimboOpSecurityCheck(boolean check) { limboOpSecurityCheck = check; }
        public void setLimboTrustedAdmins(java.util.Collection<String> admins) { limboTrustedAdmins = normalizeStringList(admins); }
        public void setLimboAllowedCommands(java.util.Collection<String> commands) { limboAllowedCommands = normalizeStringList(commands); }
        public void setLimboReminderIntervalSeconds(int seconds) { limboReminderIntervalSeconds = Math.max(0, seconds); }
        public void setDatabaseType(String type) { databaseType = type; }
        public void setDatabaseHost(String host) { databaseHost = host; }
        public void setDatabasePort(int port) { databasePort = port; }
        public void setDatabaseName(String name) { databaseName = name; }
        public void setDatabaseUsername(String username) { databaseUsername = username; }
        public void setDatabasePassword(String password) { databasePassword = password; }
        public void setDatabaseTableName(String name) { databaseTableName = name; }
        public void setDatabasePoolSize(int size) { databasePoolSize = size; }
        public void setHrmEnabled(boolean enabled) { hrmEnabled = enabled; }
        public void setDropHeads(boolean drop) { dropHeads = drop; }
        public void setHeadPlaceAsBlock(boolean place) { headPlaceAsBlock = place; }
        public void setHeadNoDespawn(boolean noDespawn) { headNoDespawn = noDespawn; }
        public void setHeadFireproof(boolean fireproof) { headFireproof = fireproof; }
        public void setHeadWearingEffects(boolean effects) { headWearingEffects = effects; }
        public void setRitualLightningStrike(boolean strike) { ritualLightningStrike = strike; }
        public void setRitualTotemEffect(boolean effect) { ritualTotemEffect = effect; }
        public void setLeaveStructureBase(boolean leave) { leaveStructureBase = leave; }
        public void setLoseInventory(boolean lose) { loseInventory = lose; }
        public void setGhostModeParticles(boolean particles) { ghostModeParticles = particles; }
        public void setSpectatorHeadRestrictRadius(int radius) { spectatorHeadRestrictRadius = radius; }
        public void setRestrictMenuAccess(boolean restrict) { restrictMenuAccess = restrict; }
        public void setCreativePlayersDropHeads(boolean drop) { creativePlayersDropHeads = drop; }
        public void setHeadBurnsInLava(boolean burns) { headBurnsInLava = burns; }
        public void setTrustedObituaryAfter(int seconds) { trustedObituaryAfter = seconds; }
        public void setFriendsObituaryAfter(int seconds) { friendsObituaryAfter = seconds; }
        public void setPublicObituaryAfter(int seconds) { publicObituaryAfter = seconds; }
        public void setReviveResistanceTicks(int ticks) { reviveResistanceTicks = ticks; }
        public void setReviveGlowingTicks(int ticks) { reviveGlowingTicks = ticks; }
        public void setSoulSandBlockTag(java.util.Collection<String> blocks) { soulSandBlockTag = normalizeBlockList(blocks); }
        public void setFlowerBlockTag(java.util.Collection<String> blocks) { flowerBlockTag = normalizeBlockList(blocks); }
        public void setOreBlockTag(java.util.Collection<String> blocks) { oreBlockTag = normalizeBlockList(blocks); }
        public void setFenceBlockTag(java.util.Collection<String> blocks) { fenceBlockTag = normalizeBlockList(blocks); }
        public void setStairBlockTag(java.util.Collection<String> blocks) { stairBlockTag = normalizeBlockList(blocks); }
        public void setDebug(boolean d) { debug = d; }
        public void setCheckForUpdates(boolean check) { checkForUpdates = check; }
        public void setWelcomeMessage(boolean welcome) { welcomeMessage = welcome; }
        public void setJoinStatusMessage(boolean joinStatus) { joinStatusMessage = joinStatus; }

        private static java.util.List<String> normalizeBlockList(java.util.Collection<String> blocks) {
            java.util.List<String> normalized = new java.util.ArrayList<>();
            for (String block : blocks) {
                if (block != null && !block.isBlank()) {
                    normalized.add(block.trim().toUpperCase(java.util.Locale.ROOT));
                }
            }
            return normalized;
        }

        private static java.util.List<String> normalizeStringList(java.util.Collection<String> items) {
            java.util.List<String> normalized = new java.util.ArrayList<>();
            for (String item : items) {
                if (item != null && !item.isBlank()) {
                    normalized.add(item.trim().toLowerCase(java.util.Locale.ROOT));
                }
            }
            return normalized;
        }
    }
}
