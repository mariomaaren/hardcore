package org.ssoggy.ssoggysouls.command;

import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;




import org.ssoggy.ssoggysouls.SSoggySouls;
import org.ssoggy.ssoggysouls.database.DatabaseManager;
import org.ssoggy.ssoggysouls.model.PlayerData;
import org.ssoggy.ssoggysouls.util.CommandUtil;
import org.ssoggy.ssoggysouls.util.MessageUtil;
import org.ssoggy.ssoggysouls.util.PermissionUtil;
import org.ssoggy.ssoggysouls.util.PlayerRevivalUtil;
import org.ssoggy.ssoggysouls.util.TabCompleteUtil;
import org.ssoggy.ssoggysouls.util.TimeUtil;
import org.ssoggy.ssoggysouls.util.AdminLogger;

public class AdminCommand implements CommandExecutor, TabCompleter {

    private static final String KEY_PLAYER = "player";
    private static final String KEY_LIVES = "lives";
    private static final String KEY_ACTION = "action";
    private static final String SUB_LIVES = "lives";
    private static final String SUB_GRACE = "grace";
    private static final String SUB_REVIVE = "revive";

    private static final String SUB_CONFIRM = "confirm";

    private static final List<String> SUB_COMMANDS = Arrays.asList(
            SUB_LIVES, SUB_GRACE, "kill", SUB_REVIVE, "reset", "info", "reload", SUB_CONFIRM, "debug", "version", "help");
    private static final List<String> LIVES_ACTIONS = Arrays.asList("set", "give", "take");
    private static final List<String> GRACE_ACTIONS = Arrays.asList("set", "remove");
    private static final List<String> CONFIRM_ACTIONS = Arrays.asList("overwrite", "stack", "cancel");

    private final SSoggySouls plugin;
    private final DatabaseManager databaseManager;

    // Tracks pending grace confirmations per sender confirmation key (class + name via getConfirmationKey)
    private final Map<String, PendingGrace> pendingGraceConfirmations = new ConcurrentHashMap<>();

    /**
     * stores pending grace confirmation data used before overwriting an existing grace period.
     *
     * @param targetUuid the UUID of the player whose grace is being set
     * @param targetName the username of the target player
     * @param requestedMillis the requested grace duration in milliseconds
     * @param existingGraceUntil the existing grace_until timestamp, if present
     * @param createdAt when this pending confirmation was created (for TTL cleanup)
     */
    private record PendingGrace(UUID targetUuid, String targetName, long requestedMillis, long existingGraceUntil, long createdAt) {}

    public AdminCommand(SSoggySouls plugin) {
        this.plugin = plugin;
        this.databaseManager = plugin.getDatabaseManager();
        // Periodically clean up stale pending confirmations (every 5 minutes)
        Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, this::cleanupStalePendingConfirmations, 6000L, 6000L);
    }

    /**
     * generates a stable key for pending grace confirmations.
     * uses sender UUID for players and name for non-player senders.
     */
    private String getConfirmationKey(CommandSender sender) {
        if (sender instanceof Player player) {
            // For players, use their UUID which is stable
            return "player:" + player.getUniqueId();
        } else {
            // For console and other non-player senders, use a stable name-based key
            // This avoids instability from proxy/plugin wrapper classes
            return "sender:" + sender.getName();
        }
    }
    /**
     * removes pending confirmations older than 5 minutes.
     */
    private void cleanupStalePendingConfirmations() {
        long now = System.currentTimeMillis();
        long fiveMinutes = 5 * 60 * 1000L;
        pendingGraceConfirmations.entrySet().removeIf(entry -> (now - entry.getValue().createdAt()) > fiveMinutes);
    }

    @SuppressWarnings("java:S3516") // onCommand always returns true by design (Bukkit CommandExecutor convention)
    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!CommandUtil.checkPermission(sender, "ssoggysouls.admin")) {
            return true;
        }

        // Security check: Prevent Limbo-only OP from using this command
        if (PermissionUtil.isBlockedByLimboOpSecurity(sender, plugin)) {
            PermissionUtil.sendSecurityBlockMessage(sender, plugin);
            return true;
        }

        if (args.length == 0) {
            sendHelp(sender);
        } else {
            dispatch(sender, args);
        }
        return true;
    }

    private void dispatch(CommandSender sender, String[] args) {
        switch (args[0].toLowerCase()) {
            case SUB_LIVES  -> handleLives(sender, args);
            case SUB_GRACE  -> handleGrace(sender, args);
            case "kill"     -> handleKill(sender, args);
            case SUB_REVIVE -> handleRevive(sender, args);
            case "reset"    -> handleReset(sender, args);
            case "info"     -> handleInfo(sender, args);
            case "reload"   -> handleReload(sender);
            case "debug"    -> handleDebug(sender, args);
            case "version"  -> handleVersion(sender);
            case "help"     -> sendHelp(sender);
            case SUB_CONFIRM  -> handleGraceConfirm(sender, args);
            default -> CommandUtil.sendInteractiveUsage(sender, MessageUtil.getRaw("usage-psadmin"), "/psadmin ");
        }
    }

    private void handleLives(CommandSender sender, String[] args) {
        if (args.length < 4) {
            CommandUtil.sendInteractiveUsage(sender, MessageUtil.getRaw("usage-psadmin-lives"), "/psadmin lives ");
            return;
        }

        String action = args[1].toLowerCase();
        if (!LIVES_ACTIONS.contains(action)) {
            CommandUtil.sendInteractiveUsage(sender, MessageUtil.getRaw("usage-psadmin-lives"), "/psadmin lives ");
            return;
        }
        String targetName = args[2];
        int amount = parseIntOrError(sender, args[3], "/psadmin lives " + action + " " + targetName + " ");
        if (amount < 0) return;

        org.ssoggy.ssoggysouls.util.DbTasks.runDbAsync(plugin, sender, () ->
                executeLivesChange(sender, targetName, action, amount));
    }

    private void executeLivesChange(CommandSender sender, String targetName,
                                     String action, int amount) {
        PlayerData playerData = databaseManager.getPlayerByName(targetName);
        if (playerData == null) {
            notFound(sender, targetName);
            return;
        }

        int newLives = computeNewLives(playerData.getLives(), action, amount);
        int maxLives = plugin.getMaxLives();
        if (maxLives > 0 && newLives > maxLives) {
            newLives = maxLives;
        }

        databaseManager.setLives(playerData.getUuid(), newLives);
        org.ssoggy.ssoggysouls.util.TabFooterUtil.refresh(plugin, playerData.getUuid());

        AdminLogger.log(plugin, sender.getName(), action + " lives for " + playerData.getUsername() + ": now " + newLives);

        send(sender, MessageUtil.get("admin-lives-updated",
                KEY_PLAYER, playerData.getUsername(),
                KEY_ACTION, action,
                KEY_LIVES, newLives));

        if (newLives <= 0) {
            send(sender, MessageUtil.get("admin-now-dead", KEY_PLAYER, playerData.getUsername()));
            if (!playerData.isDead()) {
                Player target = Bukkit.getPlayer(playerData.getUuid());
                if (target != null && target.isOnline()) {
                    Bukkit.getScheduler().runTask(plugin, () ->
                            applyDeathTransition(target));
                }
            }
        } else if (playerData.isDead()) {
            restoreOnlineSpectator(playerData);
        }
    }

    private static int computeNewLives(int current, String action, int amount) {
        return switch (action) {
            case "give" -> (int) Math.min(Integer.MAX_VALUE, (long) current + amount);
            case "take" -> Math.max(0, current - amount);
            default -> amount; // "set"
        };
    }

    private void handleGrace(CommandSender sender, String[] args) {
        if (args.length < 3) {
            CommandUtil.sendInteractiveUsage(sender, MessageUtil.getRaw("usage-psadmin-grace"), "/psadmin grace ");
            return;
        }

        String action = args[1].toLowerCase();
        String targetName = args[2];

        org.ssoggy.ssoggysouls.util.DbTasks.runDbAsync(plugin, sender, () ->
                executeGraceChange(sender, args, targetName, action));
    }

    private void executeGraceChange(CommandSender sender, String[] args,
                                     String targetName, String action) {
        PlayerData playerData = databaseManager.getPlayerByName(targetName);
        if (playerData == null) {
            notFound(sender, targetName);
            return;
        }

        if ("remove".equals(action)) {
            long now = System.currentTimeMillis();
            // IMPORTANT: We use direct timestamp check instead of isInGracePeriod() here.
            // Reason: isInGracePeriod() has legacy fallback logic (firstJoin + global config).
            // For the "grace remove" command, we only want to remove explicit grace periods
            // (grace_until > 0), not affect legacy grace calculations.
            if (playerData.getGraceUntil() <= 0 || playerData.getGraceUntil() <= now) {
                send(sender, MessageUtil.get("admin-grace-none", KEY_PLAYER, playerData.getUsername()));
                return;
            }
            // Set to 0L (not -1L) to explicitly mark grace as removed while preserving
            // the legacy grace fallback behavior if needed. This prevents the legacy
            // grace calculation from being re-triggered after explicit removal.
            databaseManager.setGraceUntil(playerData.getUuid(), 0L);
            AdminLogger.log(plugin, sender.getName(), "removed grace period for " + playerData.getUsername());
            send(sender, MessageUtil.get("admin-grace-removed",
                    KEY_PLAYER, playerData.getUsername()));
        } else {
            applyGraceSet(sender, args, playerData);
        }
    }

    private void applyGraceSet(CommandSender sender, String[] args, PlayerData data) {
        if (args.length < 4) {
            CommandUtil.sendInteractiveUsage(sender, MessageUtil.getRaw("usage-psadmin-grace-set"), "/psadmin grace set " + data.getUsername() + " ");
            return;
        }
        String timeStr = args[3];
        long millis = TimeUtil.parseTimeToMillis(timeStr);
        
        if (millis < 0) {
            CommandUtil.sendInteractiveUsage(sender,
                    MessageUtil.getRaw("admin-grace-invalid-time", "input", timeStr),
                    "/psadmin grace set " + data.getUsername() + " ");
            return;
        }

        long now = System.currentTimeMillis();

        // Issue #21: Check if grace is already active and prompt for confirmation
        if (data.getGraceUntil() > now) {
            String remaining = data.getGraceTimeRemaining(plugin.getGracePeriodMillis());
            String confirmationKey = getConfirmationKey(sender);
            pendingGraceConfirmations.put(confirmationKey,
                    new PendingGrace(data.getUuid(), data.getUsername(), millis, data.getGraceUntil(), now));

            send(sender, MessageUtil.get("admin-grace-active", KEY_PLAYER, data.getUsername(), "time_remaining", remaining));
            send(sender, MessageUtil.get("admin-confirm-choose"));
            sendGraceConfirmOptions(sender);
            return;
        }

        // No existing grace — apply directly
        long graceUntil = now + millis;
        databaseManager.setGraceUntil(data.getUuid(), graceUntil);

        String formattedTime = TimeUtil.formatTime(millis);
        AdminLogger.log(plugin, sender.getName(), "set grace period for " + data.getUsername() + " (" + formattedTime + ")");
        send(sender, MessageUtil.get("admin-grace-set-duration", KEY_PLAYER, data.getUsername(), "duration", formattedTime));
    }

    private void sendGraceConfirmOptions(CommandSender sender) {
        if (sender instanceof Player player) {
            net.kyori.adventure.text.Component message = net.kyori.adventure.text.Component.text("  ")
                    .append(net.kyori.adventure.text.Component.text("[", net.kyori.adventure.text.format.NamedTextColor.GREEN)
                            .append(net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacyAmpersand().deserialize(MessageUtil.getRaw("confirm-overwrite-label")))
                            .append(net.kyori.adventure.text.Component.text("]", net.kyori.adventure.text.format.NamedTextColor.GREEN))
                            .clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/psadmin confirm overwrite"))
                            .hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacyAmpersand().deserialize(MessageUtil.getRaw("confirm-overwrite-hint")))))
                    .append(net.kyori.adventure.text.Component.text(" "))
                    .append(net.kyori.adventure.text.Component.text("[", net.kyori.adventure.text.format.NamedTextColor.YELLOW)
                            .append(net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacyAmpersand().deserialize(MessageUtil.getRaw("confirm-stack-label")))
                            .append(net.kyori.adventure.text.Component.text("]", net.kyori.adventure.text.format.NamedTextColor.YELLOW))
                            .clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/psadmin confirm stack"))
                            .hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacyAmpersand().deserialize(MessageUtil.getRaw("confirm-stack-hint")))))
                    .append(net.kyori.adventure.text.Component.text(" "))
                    .append(net.kyori.adventure.text.Component.text("[", net.kyori.adventure.text.format.NamedTextColor.RED)
                            .append(net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacyAmpersand().deserialize(MessageUtil.getRaw("confirm-cancel-label")))
                            .append(net.kyori.adventure.text.Component.text("]", net.kyori.adventure.text.format.NamedTextColor.RED))
                            .clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/psadmin confirm cancel"))
                            .hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacyAmpersand().deserialize(MessageUtil.getRaw("confirm-cancel-hint")))));

            Bukkit.getScheduler().runTask(plugin, () -> player.sendMessage(message));
        } else {
            // Console fallback: plain text instructions
            send(sender, MessageUtil.get("admin-confirm-overwrite"));
            send(sender, MessageUtil.get("admin-confirm-stack"));
            send(sender, MessageUtil.get("admin-confirm-cancel"));
        }
    }

    private void handleGraceConfirm(CommandSender sender, String[] args) {
        if (args.length < 2) {
            CommandUtil.sendInteractiveUsage(sender, MessageUtil.getRaw("usage-psadmin-confirm"), "/psadmin confirm ");
            return;
        }

        PendingGrace pending = pendingGraceConfirmations.remove(getConfirmationKey(sender));
        if (pending == null) {
            sender.sendMessage(MessageUtil.get("admin-confirm-none-pending"));
            return;
        }

        // Check if confirmation has expired (older than 2 minutes)
        long confirmationAge = System.currentTimeMillis() - pending.createdAt();
        long twoMinutesMillis = 2 * 60 * 1000L;
        if (confirmationAge > twoMinutesMillis) {
            sender.sendMessage(MessageUtil.get("admin-confirm-expired"));
            return;
        }

        String choice = args[1].toLowerCase();
        org.ssoggy.ssoggysouls.util.DbTasks.runDbAsync(plugin, sender, () ->
                executeGraceConfirm(sender, pending, choice));
    }

    private void executeGraceConfirm(CommandSender sender, PendingGrace pending, String choice) {
        long now = System.currentTimeMillis();

        switch (choice) {
            case "overwrite" -> {
                long graceUntil = now + pending.requestedMillis();
                databaseManager.setGraceUntil(pending.targetUuid(), graceUntil);

                String formattedTime = TimeUtil.formatTime(pending.requestedMillis());
                AdminLogger.log(plugin, sender.getName(), "overwrote grace period for " + pending.targetName() + " (" + formattedTime + ")");
                // Build message before scheduling to reduce work on main thread
                String message = MessageUtil.get("admin-grace-overwritten",
                        KEY_PLAYER, pending.targetName(), "duration", formattedTime);
                Bukkit.getScheduler().runTask(plugin, () -> sender.sendMessage(message));
            }
            case "stack" -> {
                // If existing grace expired, stack from now; otherwise add to existing end time
                long baseTime = Math.max(pending.existingGraceUntil(), now);
                long graceUntil = baseTime + pending.requestedMillis();
                databaseManager.setGraceUntil(pending.targetUuid(), graceUntil);

                String totalRemaining = TimeUtil.formatTime(graceUntil - now);
                AdminLogger.log(plugin, sender.getName(), "stacked grace period for " + pending.targetName() + " (total: " + totalRemaining + ")");
                // Build message before scheduling to reduce work on main thread
                String message = MessageUtil.get("admin-grace-stacked",
                        KEY_PLAYER, pending.targetName(), "total", totalRemaining);
                Bukkit.getScheduler().runTask(plugin, () -> sender.sendMessage(message));
            }
            case "cancel" -> {
                // Build message before scheduling to reduce work on main thread
                String message = MessageUtil.get("admin-grace-cancelled");
                Bukkit.getScheduler().runTask(plugin, () -> sender.sendMessage(message));
            }
            default -> {
                // Invalid choice, re-add the pending confirmation with updated timestamp
                // to prevent premature cleanup
                PendingGrace renewed = new PendingGrace(
                    pending.targetUuid(), 
                    pending.targetName(), 
                    pending.requestedMillis(), 
                    pending.existingGraceUntil(), 
                    System.currentTimeMillis()
                );
                pendingGraceConfirmations.put(getConfirmationKey(sender), renewed);
                // Build message before scheduling to reduce work on main thread
                String message = MessageUtil.get("admin-confirm-invalid-option");
                Bukkit.getScheduler().runTask(plugin, () -> sender.sendMessage(message));
            }
        }
    }

    private void handleKill(CommandSender sender, String[] args) {
        if (args.length < 2) {
            CommandUtil.sendInteractiveUsage(sender, MessageUtil.getRaw("usage-psadmin-kill"), "/psadmin kill ");
            return;
        }

        String targetName = args[1];
        org.ssoggy.ssoggysouls.util.DbTasks.runDbAsync(plugin, sender, () ->
                executeKill(sender, targetName));
    }

    private void executeKill(CommandSender sender, String targetName) {
        PlayerData playerData = databaseManager.getPlayerByName(targetName);
        if (playerData == null) {
            notFound(sender, targetName);
            return;
        }

        if (playerData.isDead()) {
            send(sender, MessageUtil.get("admin-already-dead", KEY_PLAYER, playerData.getUsername()));
            return;
        }

        databaseManager.setLives(playerData.getUuid(), 0);
        org.ssoggy.ssoggysouls.util.TabFooterUtil.refresh(plugin, playerData.getUuid());

        AdminLogger.log(plugin, sender.getName(), "force-killed " + playerData.getUsername());
        send(sender, MessageUtil.get("admin-killed",
                KEY_PLAYER, playerData.getUsername()));

        Player target = Bukkit.getPlayer(playerData.getUuid());
        if (target != null && target.isOnline()) {
            Bukkit.getScheduler().runTask(plugin, () ->
                    applyDeathTransition(target));
        }
    }

    private void applyDeathTransition(Player target) {
        org.ssoggy.ssoggysouls.util.DeathTransitionUtil.applyDeathTransition(plugin, target);
    }

    private void handleRevive(CommandSender sender, String[] args) {
        if (args.length < 2) {
            CommandUtil.sendInteractiveUsage(sender, MessageUtil.getRaw("usage-psadmin-revive"), "/psadmin revive ");
            return;
        }

        String targetName = args[1];
        int livesToRestore = args.length >= 3
                ? parseIntOrError(sender, args[2], "/psadmin revive " + targetName + " ")
                : plugin.getLivesOnRevive();
        if (livesToRestore < 0) return;

        final int lives = livesToRestore;
        org.ssoggy.ssoggysouls.util.DbTasks.runDbAsync(plugin, sender, () ->
                executeRevive(sender, targetName, lives));
    }

    private void executeRevive(CommandSender sender, String targetName, int livesToRestore) {
        PlayerData playerData = databaseManager.getPlayerByName(targetName);
        if (playerData == null) {
            notFound(sender, targetName);
            return;
        }

        if (!playerData.isDead()) {
            send(sender, MessageUtil.get("revive-not-dead",
                    KEY_PLAYER, playerData.getUsername()));
            return;
        }

        boolean success = databaseManager.revivePlayer(playerData.getUuid(), livesToRestore);
        if (success) {
            org.ssoggy.ssoggysouls.util.TabFooterUtil.refresh(plugin, playerData.getUuid());
            AdminLogger.log(plugin, sender.getName(), "revived " + playerData.getUsername() + " (lives: " + livesToRestore + ")");
            send(sender, MessageUtil.get("revive-admin-success",
                    KEY_PLAYER, playerData.getUsername(),
                    KEY_LIVES, livesToRestore));
            restoreOnlineSpectator(playerData);

            // Remove any dropped player head items from all worlds
            plugin.removeDroppedHeads(playerData.getUuid());
        } else {
            send(sender, MessageUtil.get("command-error-database"));
        }
    }

    private void handleReset(CommandSender sender, String[] args) {
        if (args.length < 2) {
            CommandUtil.sendInteractiveUsage(sender, MessageUtil.getRaw("usage-psadmin-reset"), "/psadmin reset ");
            return;
        }

        String targetName = args[1];
        org.ssoggy.ssoggysouls.util.DbTasks.runDbAsync(plugin, sender, () ->
                executeReset(sender, targetName));
    }

    private void executeReset(CommandSender sender, String targetName) {
        PlayerData playerData = databaseManager.getPlayerByName(targetName);
        if (playerData == null) {
            notFound(sender, targetName);
            return;
        }

        int defaultLives = plugin.getDefaultLives();
        PlayerData fresh = PlayerData.createNew(playerData.getUuid(), playerData.getUsername(),
                defaultLives, plugin.getGracePeriodMillis());
        databaseManager.savePlayer(fresh);
        org.ssoggy.ssoggysouls.util.TabFooterUtil.refresh(plugin, playerData.getUuid());

        AdminLogger.log(plugin, sender.getName(), "reset " + playerData.getUsername() + " to defaults (" + defaultLives + " lives)");
        send(sender, MessageUtil.get("admin-reset",
                KEY_PLAYER, playerData.getUsername(),
                KEY_LIVES, defaultLives));

        restoreOnlineSpectator(playerData);
    }

    private void handleInfo(CommandSender sender, String[] args) {
        if (args.length < 2) {
            CommandUtil.sendInteractiveUsage(sender, MessageUtil.getRaw("usage-psadmin-info"), "/psadmin info ");
            return;
        }

        String targetName = args[1];
        org.ssoggy.ssoggysouls.util.DbTasks.runDbAsync(plugin, sender, () ->
                executeInfo(sender, targetName));
    }

    private void executeInfo(CommandSender sender, String targetName) {
        PlayerData playerData = databaseManager.getPlayerByName(targetName);
        if (playerData == null) {
            notFound(sender, targetName);
            return;
        }

        sendInfoHeader(sender, playerData);
        sendInfoDetails(sender, playerData);
        send(sender, MessageUtil.get("admin-help-footer"));
    }

    private void sendInfoHeader(CommandSender sender, PlayerData data) {
        send(sender, MessageUtil.get("admin-info-header"));
        send(sender, MessageUtil.get("admin-info-player", KEY_PLAYER, data.getUsername()));

        if (sender instanceof Player player) {
            String uuidStr = data.getUuid().toString();
            net.kyori.adventure.text.Component uuidComponent =
                    net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection()
                            .deserialize(MessageUtil.getRaw("admin-info-uuid", "uuid", "").replaceAll("%uuid%\\s*$", ""))
                .append(net.kyori.adventure.text.Component.text(uuidStr, net.kyori.adventure.text.format.NamedTextColor.WHITE))
                .clickEvent(net.kyori.adventure.text.event.ClickEvent.copyToClipboard(uuidStr))
                .hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(
                        net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection()
                                .deserialize(MessageUtil.getRaw("admin-info-uuid-copy-hint"))));
            Bukkit.getScheduler().runTask(plugin, () -> player.sendMessage(uuidComponent));
        } else {
            send(sender, MessageUtil.get("admin-info-uuid", "uuid", data.getUuid().toString()));
        }

        send(sender, MessageUtil.get("admin-info-lives", "lives", data.getLives(), "max", plugin.getMaxLives(), "deaths", data.getDeaths()));
        send(sender, MessageUtil.get("admin-info-status", "status", MessageUtil.getRaw(data.isDead() ? "admin-info-dead" : "admin-info-alive")));
    }

    private void sendInfoDetails(CommandSender sender, PlayerData data) {
        Player target = Bukkit.getPlayer(data.getUuid());
        String onlineStr;
        if (target != null && target.isOnline()) {
            onlineStr = MessageUtil.getRaw("admin-info-gamemode", "mode", target.getGameMode().name());
        } else {
            onlineStr = MessageUtil.getRaw("admin-info-offline");
        }

        send(sender, MessageUtil.get("admin-info-online", "status", onlineStr));
        send(sender, MessageUtil.get("admin-info-grace", "status", buildGraceStatus(data)));
        if (!data.isDead() && plugin.getMainServerListener() != null) {
            long cooldownLeft = plugin.getMainServerListener().getReviveCooldownRemainingSeconds(data.getUuid());
            if (cooldownLeft > 0) {
                send(sender, MessageUtil.get("admin-info-cooldown", "time",
                        org.ssoggy.ssoggysouls.util.TimeUtil.formatTime(cooldownLeft * 1000L)));
            }
        }
        send(sender, MessageUtil.get("admin-info-first-join", "time", formatTimestamp(data.getFirstJoin())));
        send(sender, MessageUtil.get("admin-info-last-death", "time",
                data.getLastDeath() == 0
                        ? MessageUtil.getRaw("admin-info-never")
                        : "&c" + formatTimestamp(data.getLastDeath())));
    }

    private String buildGraceStatus(PlayerData data) {
        if (data.getGraceUntil() > 0 && data.getGraceUntil() > System.currentTimeMillis()) {
            return MessageUtil.getRaw("admin-grace-remaining", "time", data.getGraceTimeRemaining(plugin.getGracePeriodMillis()));
        }
        long graceMillis = plugin.getGracePeriodMillis();
        if (graceMillis <= 0 && data.getGraceUntil() <= 0) {
            return MessageUtil.getRaw("admin-grace-disabled");
        }
        if (data.isInGracePeriod(graceMillis)) {
            return MessageUtil.getRaw("admin-grace-remaining", "time", data.getGraceTimeRemaining(graceMillis));
        }
        return MessageUtil.getRaw("admin-grace-expired");
    }

    private void handleVersion(CommandSender sender) {
        send(sender, MessageUtil.get("admin-version",
                "version", plugin.getPluginMeta().getVersion(),
                "mode", plugin.isLimboServer() ? "limbo" : "main",
                "db", plugin.getDatabaseType(),
                "debug", plugin.isDebugMode() ? "on" : "off"));
    }

    private void handleReload(CommandSender sender) {
        plugin.loadConfigValues();
        org.ssoggy.ssoggysouls.util.TabFooterUtil.refreshAll(plugin);
        sender.sendMessage(MessageUtil.get("reload-success"));
        plugin.getLogger().log(Level.INFO, "{0} reloaded SSoggySouls config.", sender.getName());
    }

    private void handleDebug(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(MessageUtil.get("admin-debug-status",
                    "state", MessageUtil.getRaw(plugin.isDebugMode() ? "admin-debug-on" : "admin-debug-off")));
            return;
        }
        boolean enable;
        switch (args[1].toLowerCase()) {
            case "on", "true", "enable" -> enable = true;
            case "off", "false", "disable" -> enable = false;
            default -> {
                CommandUtil.sendInteractiveUsage(sender, MessageUtil.getRaw("usage-psadmin-debug"), "/psadmin debug ");
                return;
            }
        }
        plugin.setDebugMode(enable);
        AdminLogger.log(plugin, sender.getName(), "toggled debug mode " + (enable ? "on" : "off"));
        sender.sendMessage(MessageUtil.get("admin-debug-toggled",
                "state", MessageUtil.getRaw(enable ? "admin-debug-on" : "admin-debug-off")));
    }

    private static void sendHelp(CommandSender sender) {
        sender.sendMessage(MessageUtil.get("admin-help-header"));
        sendInteractiveHelp(sender, "/psadmin lives set <player> <n>", MessageUtil.getRaw("admin-help-lives-set"), 2);
        sendInteractiveHelp(sender, "/psadmin lives give <player> <n>", MessageUtil.getRaw("admin-help-lives-give"), 1);
        sendInteractiveHelp(sender, "/psadmin lives take <player> <n>", MessageUtil.getRaw("admin-help-lives-take"), 1);
        sendInteractiveHelp(sender, "/psadmin grace set <player> <time>", MessageUtil.getRaw("admin-help-grace-set"), 0);
        sendInteractiveHelp(sender, "/psadmin grace remove <player>", MessageUtil.getRaw("admin-help-grace-remove"), 3);
        sendInteractiveHelp(sender, "/psadmin confirm <overwrite|stack|cancel>", MessageUtil.getRaw("admin-help-confirm"), 0);
        sendInteractiveHelp(sender, "/psadmin kill <player>", MessageUtil.getRaw("admin-help-kill"), 11);
        sendInteractiveHelp(sender, "/psadmin revive <player> [lives]", MessageUtil.getRaw("admin-help-revive"), 1);
        sendInteractiveHelp(sender, "/psadmin reset <player>", MessageUtil.getRaw("admin-help-reset"), 10);
        sendInteractiveHelp(sender, "/psadmin info <player>", MessageUtil.getRaw("admin-help-info"), 11);
        sendInteractiveHelp(sender, "/psadmin reload", MessageUtil.getRaw("admin-help-reload"), 18);
        sendInteractiveHelp(sender, "/psadmin version", MessageUtil.getRaw("admin-help-version"), 19);
        sendInteractiveHelp(sender, "/psadmin debug <on|off>", MessageUtil.getRaw("admin-help-debug"), 10);
        sender.sendMessage(MessageUtil.get("admin-help-footer"));
    }

    private static void sendInteractiveHelp(CommandSender sender, String command, String description, int paddingSpaces) {
        if (sender instanceof Player player) {
            String suggestCmd = command.split(" <")[0].split(" \\[")[0]; // extract base command safely
            String padding = " ".repeat(Math.max(0, paddingSpaces));

            net.kyori.adventure.text.Component message = net.kyori.adventure.text.Component.text(command + padding, net.kyori.adventure.text.format.NamedTextColor.YELLOW)
                    .append(net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacyAmpersand()
                            .deserialize(" - " + description))
                    .clickEvent(net.kyori.adventure.text.event.ClickEvent.suggestCommand(suggestCmd + " "))
                    .hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(
                            net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection()
                                    .deserialize(MessageUtil.getRaw("usage-autofill-hint"))));
            player.sendMessage(message);
        } else {
            String padding = " ".repeat(Math.max(0, paddingSpaces));
            sender.sendMessage(MessageUtil.colorize(MessageUtil.getRaw("admin-help-line",
                    "usage", command + padding, "desc", description)));
        }
    }

    private static int parseIntOrError(CommandSender sender, String text, String suggestCmd) {
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException e) {
            CommandUtil.sendInteractiveUsage(sender, MessageUtil.getRaw("error-invalid-number", "input", text), suggestCmd);
            return -1;
        }
    }

    private void notFound(CommandSender sender, String name) {
        send(sender, MessageUtil.get("revive-player-not-found", KEY_PLAYER, name));
    }

    /**
     * The execute* methods run on async threads (for DB access); Bukkit's sendMessage is
     * not thread-safe off the main thread, so hop back to the main thread to send.
     */
    private void send(CommandSender sender, String message) {
        Bukkit.getScheduler().runTask(plugin, () -> sender.sendMessage(message));
    }

    private void restoreOnlineSpectator(PlayerData data) {
        PlayerRevivalUtil.restoreOnlineSpectator(plugin, data);
    }

    private static String formatTimestamp(long millis) {
        if (millis <= 0) return "N/A";
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm");
        return sdf.format(new Date(millis));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command,
                                       String alias, String[] args) {
        // Permission is checked in onCommand (configurable message); keep it out of
        // tab suggestions for unauthorized senders as well.
        if (!sender.hasPermission("ssoggysouls.admin")) {
            return List.of();
        }
        if (args.length == 1) {
            return filterStartsWith(SUB_COMMANDS, args[0]);
        }

        String sub = args[0].toLowerCase();

        return switch (args.length) {
            case 2 -> completeArgTwo(sub, args[1]);
            case 3 -> completeArgThree(sub, args);
            case 4 -> completeArgFour(sub, args);
            default -> Collections.emptyList();
        };
    }

    private static List<String> completeArgTwo(String sub, String partial) {
        return switch (sub) {
            case SUB_LIVES -> filterStartsWith(LIVES_ACTIONS, partial);
            case SUB_GRACE -> filterStartsWith(GRACE_ACTIONS, partial);
            case SUB_CONFIRM -> filterStartsWith(CONFIRM_ACTIONS, partial);
            case "debug" -> filterStartsWith(Arrays.asList("on", "off"), partial);
            default -> playerNames(partial);
        };
    }

    private static List<String> completeArgThree(String sub, String[] args) {
        return switch (sub) {
            case SUB_LIVES, SUB_GRACE -> playerNames(args[2]);
            case SUB_REVIVE -> Arrays.asList("1", "2", "3");
            default -> Collections.emptyList();
        };
    }

    private static List<String> completeArgFour(String sub, String[] args) {
        return switch (sub) {
            case SUB_LIVES -> Arrays.asList("1", "2", "3", "5");
            case SUB_GRACE -> "set".equalsIgnoreCase(args[1])
                    ? Arrays.asList("1h", "6h", "12h", "24h", "1h30m", "2h30m")
                    : Collections.emptyList();
            default -> Collections.emptyList();
        };
    }

    private static List<String> filterStartsWith(List<String> options, String prefix) {
        return TabCompleteUtil.filterStartsWith(options, prefix);
    }

    private static List<String> playerNames(String prefix) {
        return TabCompleteUtil.getOnlinePlayerNames(prefix);
    }
}
