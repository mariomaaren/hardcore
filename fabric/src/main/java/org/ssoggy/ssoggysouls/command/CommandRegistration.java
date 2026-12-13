package org.ssoggy.ssoggysouls.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import org.ssoggy.ssoggysouls.SSoggySoulsMod;
import org.ssoggy.ssoggysouls.database.DatabaseManager;
import org.ssoggy.ssoggysouls.hrm.HeadDropListener;
import org.ssoggy.ssoggysouls.hrm.dlc.command.DlcCommandRegistration;
import org.ssoggy.ssoggysouls.hrm.dlc.listener.GhostModeEvents;
import org.ssoggy.ssoggysouls.hrm.dlc.shared.DlcDeaths;
import org.ssoggy.ssoggysouls.hrm.dlc.util.GhostState;
import org.ssoggy.ssoggysouls.listener.LimboServerListener;
import org.ssoggy.ssoggysouls.listener.MainServerListener;
import org.ssoggy.ssoggysouls.model.PlayerData;
import org.ssoggy.ssoggysouls.util.AdminLogger;
import org.ssoggy.ssoggysouls.util.MessageUtil;
import org.ssoggy.ssoggysouls.util.PermissionUtil;

import java.io.File;
import java.util.concurrent.CompletableFuture;

public class CommandRegistration {

    private static final String PLAYER = "player";
    private static final String LIVES = "lives";
    private static final java.util.concurrent.ExecutorService DB_EXECUTOR = java.util.concurrent.Executors.newCachedThreadPool(r -> {
        Thread thread = new Thread(r, "SSoggySouls-Cmd-DB-" + System.identityHashCode(r));
        thread.setDaemon(true);
        return thread;
    });

    /** Pending /psadmin grace confirmations per sender, mirroring Paper's AdminCommand (issue #21). */
    private static final java.util.Map<String, PendingGrace> PENDING_GRACE_CONFIRMATIONS = new java.util.concurrent.ConcurrentHashMap<>();

    private record PendingGrace(java.util.UUID targetUuid, String targetName, long requestedMillis, long existingGraceUntil, long createdAt) {}

    private CommandRegistration() {
        // Utility class
    }

    /**
     * Runs a database-backed command task on the DB pool. Unlike a bare
     * {@code CompletableFuture.runAsync}, an exception (e.g. the database went away
     * mid-query) is logged and reported to the sender instead of vanishing silently.
     */
    static void runDbTask(CommandSourceStack source, Runnable body) { // visible for testing
        CompletableFuture.runAsync(() -> {
            try {
                body.run();
            } catch (Exception e) {
                org.ssoggy.ssoggysouls.SSoggySoulsMod.LOGGER.error("Async command task failed", e);
                source.getServer().execute(() ->
                        source.sendFailure(MessageUtil.get("command-error-database")));
            }
        }, DB_EXECUTOR);
    }

    public static void register(SSoggySoulsMod plugin, DatabaseManager db) {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            registerStatusCommand(dispatcher, db);
            registerReviveCommand(dispatcher, plugin, db);
            registerSetLivesCommand(dispatcher, db);
            registerAdminLogCommand(dispatcher, plugin);
            registerAdminCommand(dispatcher, db);
            registerLimboTravelCommands(dispatcher, db);
            registerSetLimboSpawnCommand(dispatcher);
            DlcCommandRegistration.register(dispatcher, db);
        });
    }

    /**
     * Compact /psadmin (alias /psa) for the loader builds: lives, revive, kill,
     * grace, reset, info, reload — mirroring the Paper plugin's AdminCommand.
     */
    private static void registerAdminCommand(CommandDispatcher<CommandSourceStack> dispatcher, DatabaseManager db) {
        var admin = Commands.literal("psadmin")
            .requires(source -> source.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_ADMIN))
            .executes(context -> sendAdminHelp(context.getSource()));

        for (String livesAction : new String[]{"set", "give", "take"}) {
            admin.then(Commands.literal("lives").then(Commands.literal(livesAction)
                .then(Commands.argument(PLAYER, StringArgumentType.word())
                    .then(Commands.argument("amount", IntegerArgumentType.integer(0))
                        .executes(context -> adminLives(context, db, livesAction))))));
        }

        admin.then(Commands.literal("revive")
            .then(Commands.argument(PLAYER, StringArgumentType.word())
                .executes(context -> {
                    CommandSourceStack source = context.getSource();
                    if (PermissionUtil.isBlockedByLimboOpSecurity(source)) {
                        PermissionUtil.sendSecurityBlockMessage(source);
                        return 0;
                    }
                    String targetName = StringArgumentType.getString(context, PLAYER);
                    runDbTask(source, () -> executeRevive(targetName, source, db));
                    return 1;
                })));

        admin.then(Commands.literal("kill")
            .then(Commands.argument(PLAYER, StringArgumentType.word())
                .executes(context -> adminKill(context, db))));

        admin.then(Commands.literal("grace")
            .executes(context -> {
                context.getSource().sendFailure(MessageUtil.get("usage-psadmin-grace").copy()
                    .withStyle(style -> style.withColor(net.minecraft.ChatFormatting.RED)
                        .withClickEvent(new net.minecraft.network.chat.ClickEvent.SuggestCommand("/psadmin grace "))
                        .withHoverEvent(new net.minecraft.network.chat.HoverEvent.ShowText(MessageUtil.get("click-to-autofill").copy().withStyle(net.minecraft.ChatFormatting.GRAY)))));
                return 0;
            })
            .then(Commands.literal("set")
                .then(Commands.argument(PLAYER, StringArgumentType.word())
                    .executes(context -> {
                        String targetName = StringArgumentType.getString(context, PLAYER);
                        context.getSource().sendFailure(MessageUtil.get("usage-psadmin-grace-set", "player", targetName).copy()
                            .withStyle(style -> style.withColor(net.minecraft.ChatFormatting.RED)
                                .withClickEvent(new net.minecraft.network.chat.ClickEvent.SuggestCommand("/psadmin grace set " + targetName + " "))
                                .withHoverEvent(new net.minecraft.network.chat.HoverEvent.ShowText(MessageUtil.get("click-to-autofill").copy().withStyle(net.minecraft.ChatFormatting.GRAY)))));
                        return 0;
                    })
                    .then(Commands.argument("time", StringArgumentType.greedyString())
                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(java.util.List.of("1h", "6h", "12h", "24h", "1h30m", "2h30m"), builder))
                        .executes(context -> adminGrace(context, db, true)))))
            .then(Commands.literal("remove")
                .then(Commands.argument(PLAYER, StringArgumentType.word())
                    .executes(context -> adminGrace(context, db, false)))));

        admin.then(Commands.literal("confirm")
            .then(Commands.argument("option", StringArgumentType.word())
                .suggests((context, builder) -> SharedSuggestionProvider.suggest(java.util.List.of("overwrite", "stack", "cancel"), builder))
                .executes(context -> adminConfirm(context, db))));

        admin.then(Commands.literal("reset")
            .then(Commands.argument(PLAYER, StringArgumentType.word())
                .executes(context -> adminReset(context, db))));

        admin.then(Commands.literal("info")
            .then(Commands.argument(PLAYER, StringArgumentType.word())
                .executes(context -> adminInfo(context, db))));

        admin.then(Commands.literal("reload")
            .executes(context -> {
                org.ssoggy.ssoggysouls.util.ConfigManager.load();
                org.ssoggy.ssoggysouls.util.MessageUtil.loadMessages(); // apply edited message strings without a restart
                context.getSource().sendSuccess(() -> MessageUtil.get("reload-success"), true);
                AdminLogger.log(context.getSource().getTextName(), "Reloaded config");
                return 1;
            }));

        admin.then(Commands.literal("help")
            .executes(context -> sendAdminHelp(context.getSource())));
        admin.then(Commands.literal("version")
            .executes(context -> {
                var cfg = org.ssoggy.ssoggysouls.util.ConfigManager.getConfig();
                context.getSource().sendSuccess(() -> MessageUtil.get("admin-version",
                        "version", net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer(org.ssoggy.ssoggysouls.SSoggySoulsMod.MOD_ID).map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("dev"),
                        "mode", cfg.isLimboServer() ? "limbo" : "main",
                        "db", cfg.getDatabaseType(),
                        "debug", cfg.isDebug() ? "on" : "off"), false);
                return 1;
            }));
        admin.then(Commands.literal("debug")
            .executes(context -> {
                var cfg = org.ssoggy.ssoggysouls.util.ConfigManager.getConfig();
                context.getSource().sendSuccess(() -> MessageUtil.get("admin-debug-status", "state", MessageUtil.getNoPrefix(cfg.isDebug() ? "admin-debug-on" : "admin-debug-off")), false);
                return 1;
            })
            .then(Commands.argument("state", StringArgumentType.word())
                .executes(context -> {
                    String state = StringArgumentType.getString(context, "state").toLowerCase(java.util.Locale.ROOT);
                    boolean enable;
                    if (state.equals("on") || state.equals("true") || state.equals("enable")) {
                        enable = true;
                    } else if (state.equals("off") || state.equals("false") || state.equals("disable")) {
                        enable = false;
                    } else {
                        context.getSource().sendFailure(org.ssoggy.ssoggysouls.util.MessageUtil.get("usage-psadmin-debug"));
                        return 0;
                    }
                    var cfg = org.ssoggy.ssoggysouls.util.ConfigManager.getConfig();
                    cfg.setDebug(enable);
                    org.ssoggy.ssoggysouls.util.ConfigManager.save();
                    AdminLogger.log(context.getSource().getTextName(), "toggled debug mode " + (enable ? "on" : "off"));
                    context.getSource().sendSuccess(() -> MessageUtil.get("admin-debug-toggled", "state", MessageUtil.getNoPrefix(enable ? "admin-debug-on" : "admin-debug-off")), true);
                    return 1;
                })));

        dispatcher.register(admin);
        dispatcher.register(Commands.literal("psa")
            .requires(source -> source.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_ADMIN))
            .redirect(dispatcher.getRoot().getChild("psadmin")));
    }

    private static int adminLives(CommandContext<CommandSourceStack> context, DatabaseManager db, String action) {
        CommandSourceStack source = context.getSource();
        if (PermissionUtil.isBlockedByLimboOpSecurity(source)) {
            PermissionUtil.sendSecurityBlockMessage(source);
            return 0;
        }
        String targetName = StringArgumentType.getString(context, PLAYER);
        int amount = IntegerArgumentType.getInteger(context, "amount");
        runDbTask(source, () -> {
            PlayerData data = db.getPlayerByName(targetName);
            if (data == null) {
                source.getServer().execute(() -> source.sendFailure(MessageUtil.get("revive-not-found", PLAYER, targetName)));
                return;
            }
            int max = org.ssoggy.ssoggysouls.util.ConfigManager.getConfig().getMaxLives();
            int current = data.getLives();
            int newLives = switch (action) {
                case "give" -> max > 0 ? Math.min(max, current + amount) : current + amount;
                case "take" -> Math.max(0, current - amount);
                default -> max > 0 ? Math.min(max, amount) : amount;
            };
            db.setLives(data.getUuid(), newLives);
            LimboServerListener.setCachedDead(data.getUuid(), newLives <= 0);
            AdminLogger.log(source.getTextName(), action + " lives for " + data.getUsername() + ": now " + newLives);
            source.getServer().execute(() -> {
                source.sendSuccess(() -> MessageUtil.get("admin-setlives-success", PLAYER, data.getUsername(), LIVES, newLives), true);
                ServerPlayer target = source.getServer().getPlayerList().getPlayer(data.getUuid());
                if (target != null && newLives <= 0 && !data.isDead()) {
                    applyAdminKill(source.getServer(), target);
                }
            });
        });
        return 1;
    }

    private static int adminKill(CommandContext<CommandSourceStack> context, DatabaseManager db) {
        CommandSourceStack source = context.getSource();
        if (PermissionUtil.isBlockedByLimboOpSecurity(source)) {
            PermissionUtil.sendSecurityBlockMessage(source);
            return 0;
        }
        String targetName = StringArgumentType.getString(context, PLAYER);
        runDbTask(source, () -> {
            PlayerData data = db.getPlayerByName(targetName);
            if (data == null) {
                source.getServer().execute(() -> source.sendFailure(MessageUtil.get("revive-not-found", PLAYER, targetName)));
                return;
            }
            if (data.isDead()) {
                source.getServer().execute(() -> source.sendFailure(MessageUtil.get("admin-already-dead", "player", data.getUsername())));
                return;
            }
            db.setLives(data.getUuid(), 0);
            LimboServerListener.setCachedDead(data.getUuid(), true);
            AdminLogger.log(source.getTextName(), "Force-killed " + data.getUsername());
            source.getServer().execute(() -> {
                source.sendSuccess(() -> MessageUtil.get("admin-killed", "player", data.getUsername()), true);
                ServerPlayer target = source.getServer().getPlayerList().getPlayer(data.getUuid());
                if (target != null) {
                    applyAdminKill(source.getServer(), target);
                }
            });
        });
        return 1;
    }

    /** Puts an online player into their dead state after an admin kill (lives set to 0). */
    private static void applyAdminKill(MinecraftServer server, ServerPlayer target) {
        org.ssoggy.ssoggysouls.util.TitleUtil.show(target, "title-final-death");
        org.ssoggy.ssoggysouls.util.SoundFxUtil.playFinalDeath(target);
        if (org.ssoggy.ssoggysouls.util.ConfigManager.getConfig().isSendToLimboOnDeath()) {
            target.sendSystemMessage(MessageUtil.get("death-sending-to-limbo"));
            org.ssoggy.ssoggysouls.util.ServerTransferUtil.sendToLimbo(target);
            return;
        }
        GhostModeEvents.updateGhostStatus(target.getUUID(), true);
        target.setGameMode(GameType.ADVENTURE);
        MainServerListener.setGhostModeAttributes(target, true);
        target.sendSystemMessage(MessageUtil.get("death-now-ghost"));
    }

    private static int adminGrace(CommandContext<CommandSourceStack> context, DatabaseManager db, boolean set) {
        CommandSourceStack source = context.getSource();
        if (PermissionUtil.isBlockedByLimboOpSecurity(source)) {
            PermissionUtil.sendSecurityBlockMessage(source);
            return 0;
        }
        String targetName = StringArgumentType.getString(context, PLAYER);
        String timeStr = set ? StringArgumentType.getString(context, "time") : null;
        runDbTask(source, () -> {
            PlayerData data = db.getPlayerByName(targetName);
            if (data == null) {
                source.getServer().execute(() -> source.sendFailure(MessageUtil.get("revive-not-found", PLAYER, targetName)));
                return;
            }
            long now = System.currentTimeMillis();
            if (!set) {
                if (data.getGraceUntil() <= 0 || data.getGraceUntil() <= now) {
                    source.getServer().execute(() -> source.sendFailure(MessageUtil.get("admin-grace-none", PLAYER, data.getUsername())));
                    return;
                }
                db.setGraceUntil(data.getUuid(), 0L);
                AdminLogger.log(source.getTextName(), "Removed grace period for " + data.getUsername());
                source.getServer().execute(() -> source.sendSuccess(() -> MessageUtil.get("admin-grace-removed", "player", data.getUsername()), true));
                return;
            }
            long millis = org.ssoggy.ssoggysouls.util.ConfigManager.parseGracePeriod(timeStr);
            if (millis < 0) {
                source.getServer().execute(() -> source.sendFailure(MessageUtil.get("admin-grace-invalid-time", "input", timeStr)));
                return;
            }
            // Paper parity (issue #21): an active grace period is never overwritten
            // silently — ask the admin to overwrite, stack, or cancel first.
            if (data.getGraceUntil() > now) {
                long gracePeriodMillis = org.ssoggy.ssoggysouls.util.TimeUtil.parseTimeToMillis(
                        org.ssoggy.ssoggysouls.util.ConfigManager.getConfig().getGracePeriod());
                String remaining = data.getGraceTimeRemaining(gracePeriodMillis);
                PENDING_GRACE_CONFIRMATIONS.entrySet().removeIf(e -> now - e.getValue().createdAt() > 5 * 60 * 1000L); // evict stale entries
                PENDING_GRACE_CONFIRMATIONS.put(source.getTextName(),
                        new PendingGrace(data.getUuid(), data.getUsername(), millis, data.getGraceUntil(), now));
                source.getServer().execute(() -> {
                    source.sendFailure(MessageUtil.get("admin-grace-active", PLAYER, data.getUsername(), "time_remaining", remaining));
                    source.sendSystemMessage(MessageUtil.get("admin-confirm-choose"));
                    sendGraceConfirmOptions(source);
                });
                return;
            }
            db.setGraceUntil(data.getUuid(), now + millis);
            String formattedTime = org.ssoggy.ssoggysouls.util.TimeUtil.formatTime(millis);
            AdminLogger.log(source.getTextName(), "Set grace period for " + data.getUsername() + " (" + formattedTime + ")");
            source.getServer().execute(() -> source.sendSuccess(() -> MessageUtil.get("admin-grace-set-duration", "player", data.getUsername(), "duration", formattedTime), true));
        });
        return 1;
    }

    private static int adminConfirm(CommandContext<CommandSourceStack> context, DatabaseManager db) {
        CommandSourceStack source = context.getSource();
        if (PermissionUtil.isBlockedByLimboOpSecurity(source)) {
            PermissionUtil.sendSecurityBlockMessage(source);
            return 0;
        }
        String choice = StringArgumentType.getString(context, "option").toLowerCase();
        PendingGrace pending = PENDING_GRACE_CONFIRMATIONS.remove(source.getTextName());
        if (pending == null) {
            source.sendFailure(MessageUtil.get("admin-confirm-none-pending"));
            return 0;
        }
        if (System.currentTimeMillis() - pending.createdAt() > 2 * 60 * 1000L) {
            source.sendFailure(MessageUtil.get("admin-confirm-expired"));
            return 0;
        }
        runDbTask(source, () -> {
            long now = System.currentTimeMillis();
            switch (choice) {
                case "overwrite" -> {
                    db.setGraceUntil(pending.targetUuid(), now + pending.requestedMillis());
                    String formattedTime = org.ssoggy.ssoggysouls.util.TimeUtil.formatTime(pending.requestedMillis());
                    AdminLogger.log(source.getTextName(), "Overwrote grace period for " + pending.targetName() + " (" + formattedTime + ")");
                    source.getServer().execute(() -> source.sendSuccess(() -> MessageUtil.get("admin-grace-overwritten", PLAYER, pending.targetName(), "duration", formattedTime), true));
                }
                case "stack" -> {
                    long baseTime = Math.max(pending.existingGraceUntil(), now);
                    long graceUntil = baseTime + pending.requestedMillis();
                    db.setGraceUntil(pending.targetUuid(), graceUntil);
                    String totalRemaining = org.ssoggy.ssoggysouls.util.TimeUtil.formatTime(graceUntil - now);
                    AdminLogger.log(source.getTextName(), "Stacked grace period for " + pending.targetName() + " (total: " + totalRemaining + ")");
                    source.getServer().execute(() -> source.sendSuccess(() -> MessageUtil.get("admin-grace-stacked", PLAYER, pending.targetName(), "total", totalRemaining), true));
                }
                case "cancel" -> source.getServer().execute(() -> source.sendSystemMessage(MessageUtil.get("admin-grace-cancelled")));
                default -> {
                    // Invalid choice: re-add the pending confirmation with a fresh timestamp
                    PENDING_GRACE_CONFIRMATIONS.put(source.getTextName(), new PendingGrace(
                            pending.targetUuid(), pending.targetName(), pending.requestedMillis(), pending.existingGraceUntil(), System.currentTimeMillis()));
                    source.getServer().execute(() -> source.sendFailure(MessageUtil.get("admin-confirm-invalid-option")));
                }
            }
        });
        return 1;
    }

    private static void sendGraceConfirmOptions(CommandSourceStack source) {
        net.minecraft.server.level.ServerPlayer player = source.getPlayer();
        if (player == null) {
            // Console fallback: plain text instructions
            source.sendFailure(MessageUtil.get("admin-confirm-overwrite"));
            source.sendFailure(MessageUtil.get("admin-confirm-stack"));
            source.sendFailure(MessageUtil.get("admin-confirm-cancel"));
            return;
        }
        net.minecraft.network.chat.Component message = net.minecraft.network.chat.Component.literal("  ")
                .append(bracketOption(net.minecraft.ChatFormatting.GREEN, "confirm-overwrite-label", "confirm-overwrite-hint", "/psadmin confirm overwrite"))
                .append(net.minecraft.network.chat.Component.literal(" "))
                .append(bracketOption(net.minecraft.ChatFormatting.YELLOW, "confirm-stack-label", "confirm-stack-hint", "/psadmin confirm stack"))
                .append(net.minecraft.network.chat.Component.literal(" "))
                .append(bracketOption(net.minecraft.ChatFormatting.RED, "confirm-cancel-label", "confirm-cancel-hint", "/psadmin confirm cancel"));
        player.sendSystemMessage(message);
    }

    private static net.minecraft.network.chat.Component bracketOption(net.minecraft.ChatFormatting color, String labelKey, String hintKey, String command) {
        return net.minecraft.network.chat.Component.literal("[").withStyle(color)
                .append(net.minecraft.network.chat.Component.literal(MessageUtil.getRawString(labelKey))
                        .withStyle(style -> style.withColor(color).withBold(true)))
                .append(net.minecraft.network.chat.Component.literal("]").withStyle(color))
                .withStyle(style -> style
                        .withClickEvent(new net.minecraft.network.chat.ClickEvent.RunCommand(command))
                        .withHoverEvent(new net.minecraft.network.chat.HoverEvent.ShowText(
                                net.minecraft.network.chat.Component.literal(MessageUtil.getRawString(hintKey)).withStyle(net.minecraft.ChatFormatting.GRAY))));
    }

    private static int adminReset(CommandContext<CommandSourceStack> context, DatabaseManager db) {
        CommandSourceStack source = context.getSource();
        if (PermissionUtil.isBlockedByLimboOpSecurity(source)) {
            PermissionUtil.sendSecurityBlockMessage(source);
            return 0;
        }
        String targetName = StringArgumentType.getString(context, PLAYER);
        runDbTask(source, () -> {
            PlayerData data = db.getPlayerByName(targetName);
            if (data == null) {
                source.getServer().execute(() -> source.sendFailure(MessageUtil.get("revive-not-found", PLAYER, targetName)));
                return;
            }
            int defaultLives = org.ssoggy.ssoggysouls.util.ConfigManager.getConfig().getDefaultLives();
            PlayerData fresh = PlayerData.createNew(data.getUuid(), data.getUsername(), defaultLives,
                    org.ssoggy.ssoggysouls.util.ConfigManager.parseGracePeriod(org.ssoggy.ssoggysouls.util.ConfigManager.getConfig().getGracePeriod()));
            db.savePlayer(fresh);
            LimboServerListener.setCachedDead(data.getUuid(), false);
            AdminLogger.log(source.getTextName(), "Reset " + data.getUsername() + " to defaults");
            source.getServer().execute(() -> {
                source.sendSuccess(() -> MessageUtil.get("admin-reset", "player", data.getUsername(), "lives", defaultLives), true);
                ServerPlayer target = source.getServer().getPlayerList().getPlayer(data.getUuid());
                if (target != null && data.isDead()) {
                    target.setGameMode(GameType.SURVIVAL);
                    MainServerListener.setGhostModeAttributes(target, false);
                    target.sendSystemMessage(MessageUtil.get("revive-success"));
                    org.ssoggy.ssoggysouls.util.TitleUtil.show(target, "title-revived");
                    org.ssoggy.ssoggysouls.util.SoundFxUtil.playRevive(target);
                }
            });
        });
        return 1;
    }

    private static String graceStatus(org.ssoggy.ssoggysouls.model.PlayerData data) {
        long graceMillis = org.ssoggy.ssoggysouls.util.ConfigManager.parseGracePeriod(
                org.ssoggy.ssoggysouls.util.ConfigManager.getConfig().getGracePeriod());
        if (data.isInGracePeriod(graceMillis)) {
            return MessageUtil.getRaw("admin-grace-remaining", "time", data.getGraceTimeRemaining(graceMillis));
        }
        if (graceMillis <= 0 && data.getGraceUntil() <= 0) {
            return MessageUtil.getRaw("admin-grace-disabled");
        }
        return MessageUtil.getRaw("admin-grace-expired");
    }

    private static int sendAdminHelp(net.minecraft.commands.CommandSourceStack src) {
        src.sendSystemMessage(org.ssoggy.ssoggysouls.util.MessageUtil.get("admin-help-header"));
        sendAdminHelpLine(src, "/psadmin lives set|give|take <player> <n>", "admin-help-lives-set");
        sendAdminHelpLine(src, "/psadmin grace set <player> <time>", "admin-help-grace-set");
        sendAdminHelpLine(src, "/psadmin grace remove <player>", "admin-help-grace-remove");
        sendAdminHelpLine(src, "/psadmin confirm <overwrite|stack|cancel>", "admin-help-confirm");
        sendAdminHelpLine(src, "/psadmin kill <player>", "admin-help-kill");
        sendAdminHelpLine(src, "/psadmin revive <player> [lives]", "admin-help-revive");
        sendAdminHelpLine(src, "/psadmin reset <player>", "admin-help-reset");
        sendAdminHelpLine(src, "/psadmin info <player>", "admin-help-info");
        sendAdminHelpLine(src, "/psadmin reload", "admin-help-reload");
        sendAdminHelpLine(src, "/psadmin version", "admin-help-version");
        sendAdminHelpLine(src, "/psadmin debug <on|off>", "admin-help-debug");
        src.sendSystemMessage(org.ssoggy.ssoggysouls.util.MessageUtil.get("admin-help-footer"));
        return 1;
    }

    private static void sendAdminHelpLine(net.minecraft.commands.CommandSourceStack src, String usage, String descKey) {
        src.sendSystemMessage(org.ssoggy.ssoggysouls.util.MessageUtil.getNoPrefix("admin-help-line",
                "usage", usage, "desc", org.ssoggy.ssoggysouls.util.MessageUtil.getRawString(descKey)));
    }

    private static int adminInfo(CommandContext<CommandSourceStack> context, DatabaseManager db) {
        CommandSourceStack source = context.getSource();
        String targetName = StringArgumentType.getString(context, PLAYER);
        runDbTask(source, () -> {
            PlayerData data = db.getPlayerByName(targetName);
            if (data == null) {
                source.getServer().execute(() -> source.sendFailure(MessageUtil.get("revive-not-found", PLAYER, targetName)));
                return;
            }
            source.getServer().execute(() -> {
                source.sendSystemMessage(MessageUtil.get("admin-info-header"));
                source.sendSystemMessage(MessageUtil.get("admin-info-player", "player", data.getUsername()));
                String uuidStr = data.getUuid().toString();
                source.sendSystemMessage(net.minecraft.network.chat.Component.empty()
                        .append(MessageUtil.get("admin-info-uuid", "uuid", uuidStr))
                        .withStyle(style -> style
                                .withClickEvent(new net.minecraft.network.chat.ClickEvent.CopyToClipboard(uuidStr))
                                .withHoverEvent(new net.minecraft.network.chat.HoverEvent.ShowText(
                                        MessageUtil.getNoPrefix("admin-info-uuid-copy-hint")))));
                source.sendSystemMessage(MessageUtil.get("admin-info-lives", "lives", data.getLives(), "deaths", data.getDeaths()));
                source.sendSystemMessage(MessageUtil.get("admin-info-status", "status", MessageUtil.getRaw(data.isDead() ? "admin-info-dead" : "admin-info-alive")));
                net.minecraft.server.level.ServerPlayer target = source.getServer().getPlayerList().getPlayer(data.getUuid());
                source.sendSystemMessage(MessageUtil.get("admin-info-online", "status",
                        target != null ? MessageUtil.getRaw("admin-info-gamemode", "mode", target.gameMode.getGameModeForPlayer()) : MessageUtil.getRaw("admin-info-offline")));
                source.sendSystemMessage(MessageUtil.get("admin-info-grace", "status", graceStatus(data)));
                if (!data.isDead()) {
                    long cooldownLeft = org.ssoggy.ssoggysouls.listener.MainServerListener.getReviveCooldownRemainingSeconds(data.getUuid());
                    if (cooldownLeft > 0) {
                        source.sendSystemMessage(MessageUtil.get("admin-info-cooldown",
                                "time", org.ssoggy.ssoggysouls.util.TimeUtil.formatTime(cooldownLeft * 1000L)));
                    }
                }
                source.sendSystemMessage(MessageUtil.get("admin-info-first-join", "time", new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm").format(new java.util.Date(data.getFirstJoin()))));
                source.sendSystemMessage(MessageUtil.get("admin-info-last-death", "time", data.getLastDeath() == 0 ? MessageUtil.getRaw("admin-info-never") : "§c" + new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm").format(new java.util.Date(data.getLastDeath()))));
            });
        });
        return 1;
    }

    /**
     * /limbo (visit Limbo from Main) and /leavelimbo + /hub (return from Limbo),
     * mirroring the Paper plugin's VisitLimboCommand/LeaveLimboCommand.
     */
    private static void registerLimboTravelCommands(CommandDispatcher<CommandSourceStack> dispatcher, DatabaseManager db) {
        for (String name : new String[]{"limbo", "visitlimbo"}) {
        dispatcher.register(Commands.literal(name)
            .executes(context -> {
                CommandSourceStack source = context.getSource();
                if (!source.isPlayer()) {
                    source.sendFailure(MessageUtil.get("admin-players-only"));
                    return 0;
                }
                ServerPlayer player = source.getPlayer();
                var cfg = org.ssoggy.ssoggysouls.util.ConfigManager.getConfig();
                if (cfg.isLimboServer()) {
                    source.sendFailure(MessageUtil.get("limbo-not-in-limbo"));
                    return 0;
                }
                if (cfg.isSingleServerDatabase()) {
                    source.sendFailure(MessageUtil.get("limbo-visit-single-server"));
                    return 0;
                }
                runDbTask(source, () -> {
                    boolean dead = db.isPlayerDead(player.getUUID());
                    source.getServer().execute(() -> {
                        if (dead) {
                            source.sendFailure(MessageUtil.get("limbo-visit-already-dead"));
                        } else {
                            player.sendSystemMessage(MessageUtil.get("limbo-visit-going"));
                            org.ssoggy.ssoggysouls.util.ServerTransferUtil.sendToLimbo(player);
                        }
                    });
                });
                return 1;
            })
        );
        }

        for (String name : new String[]{"leavelimbo", "hub"}) {
            dispatcher.register(Commands.literal(name)
                .executes(context -> {
                    CommandSourceStack source = context.getSource();
                    if (!source.isPlayer()) {
                        source.sendFailure(MessageUtil.get("admin-players-only"));
                        return 0;
                    }
                    ServerPlayer player = source.getPlayer();
                    var cfg = org.ssoggy.ssoggysouls.util.ConfigManager.getConfig();
                    if (!cfg.isLimboServer()) {
                        source.sendFailure(MessageUtil.get("limbo-not-in-limbo"));
                        return 0;
                    }
                    runDbTask(source, () -> {
                        boolean dead = db.isPlayerDead(player.getUUID());
                        source.getServer().execute(() -> {
                            if (dead) {
                                source.sendFailure(MessageUtil.get("limbo-cannot-leave"));
                            } else {
                                player.sendSystemMessage(MessageUtil.get("limbo-leaving"));
                                org.ssoggy.ssoggysouls.util.ServerTransferUtil.sendToMain(player);
                            }
                        });
                    });
                    return 1;
                })
            );
        }
    }

    private static void registerSetLimboSpawnCommand(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("setlimbospawn")
            .requires(source -> source.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_ADMIN))
            .executes(context -> {
                CommandSourceStack source = context.getSource();
                if (!source.isPlayer()) {
                    source.sendFailure(MessageUtil.get("admin-players-only"));
                    return 0;
                }
                ServerPlayer player = source.getPlayer();
                var cfg = org.ssoggy.ssoggysouls.util.ConfigManager.getConfig();
                if (!cfg.isLimboServer()) {
                    source.sendFailure(MessageUtil.get("not-limbo-server"));
                    return 0;
                }
                cfg.setLimboSpawnWorld(player.level().dimension().identifier().toString());
                cfg.setLimboSpawnX(player.getX());
                cfg.setLimboSpawnY(player.getY());
                cfg.setLimboSpawnZ(player.getZ());
                cfg.setLimboSpawnYaw(player.getYRot());
                cfg.setLimboSpawnPitch(player.getXRot());
                org.ssoggy.ssoggysouls.util.ConfigManager.save();
                source.sendSuccess(() -> MessageUtil.get("limbo-spawn-set"), true);
                return 1;
            })
        );
    }

    private static void registerStatusCommand(CommandDispatcher<CommandSourceStack> dispatcher, DatabaseManager db) {
        dispatcher.register(Commands.literal("pstatus")
            .executes(context -> {
                CommandSourceStack source = context.getSource();
                if (!source.isPlayer()) {
                    source.sendFailure(MessageUtil.get("admin-players-only"));
                    return 0;
                }
                ServerPlayer player = source.getPlayer();

                runDbTask(source, () -> {
                    PlayerData data = db.getPlayer(player.getUUID());
                    source.getServer().execute(() -> {
                        if (data != null) {
                            long graceMillis = org.ssoggy.ssoggysouls.util.ConfigManager.parseGracePeriod(
                                    org.ssoggy.ssoggysouls.util.ConfigManager.getConfig().getGracePeriod());
                            if (data.isDead()) {
                                source.sendSuccess(() -> MessageUtil.get("status-self-dead", "deaths", data.getDeaths()), false);
                            } else if (data.isInGracePeriod(graceMillis)) {
                                source.sendSuccess(() -> MessageUtil.get("status-self-grace",
                                        LIVES, data.getLives(),
                                        "time_remaining", data.getGraceTimeRemaining(graceMillis), "deaths", data.getDeaths()), false);
                            } else {
                                source.sendSuccess(() -> MessageUtil.get("status-self", LIVES, data.getLives(), "deaths", data.getDeaths()), false);
                                long cooldownLeft = org.ssoggy.ssoggysouls.listener.MainServerListener.getReviveCooldownRemainingSeconds(data.getUuid());
                                if (cooldownLeft > 0) {
                                    source.sendSuccess(() -> MessageUtil.get("status-self-cooldown",
                                            "time", org.ssoggy.ssoggysouls.util.TimeUtil.formatTime(cooldownLeft * 1000L)), false);
                                }
                            }
                        } else {
                            source.sendFailure(MessageUtil.get("status-not-found", PLAYER, player.getScoreboardName()));
                        }
                    });
                });
                return 1;
            })
            .then(Commands.argument(PLAYER, StringArgumentType.word())
                .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                        org.ssoggy.ssoggysouls.util.DbTasks.sortedNames(context.getSource().getServer().getPlayerNames()), builder))
                .executes(context -> {
                    String targetName = StringArgumentType.getString(context, PLAYER);
                    CommandSourceStack source = context.getSource();

                    runDbTask(source, () -> {
                        PlayerData data = db.getPlayerByName(targetName);
                        if (data == null) {
                            source.getServer().execute(() ->
                                source.sendFailure(MessageUtil.get("status-not-found", PLAYER, targetName)));
                            return;
                        }

                        long graceMillis = org.ssoggy.ssoggysouls.util.ConfigManager.parseGracePeriod(
                                org.ssoggy.ssoggysouls.util.ConfigManager.getConfig().getGracePeriod());
                        if (data.isDead()) {
                            source.getServer().execute(() ->
                                source.sendSuccess(() -> MessageUtil.get("status-other-dead",
                                        PLAYER, data.getUsername(),
                                        "time", data.getLastDeath() > 0
                                                ? new java.text.SimpleDateFormat("MMM d, HH:mm").format(new java.util.Date(data.getLastDeath()))
                                                : MessageUtil.getRawString("admin-info-never")), false));
                        } else if (data.isInGracePeriod(graceMillis)) {
                            source.getServer().execute(() ->
                                source.sendSuccess(() -> MessageUtil.get("status-other-grace",
                                        PLAYER, data.getUsername(),
                                        LIVES, data.getLives(),
                                        "time_remaining", data.getGraceTimeRemaining(graceMillis), "deaths", data.getDeaths()), false));
                        } else {
                            source.getServer().execute(() ->
                                source.sendSuccess(() -> MessageUtil.get("status-other-alive",
                                        PLAYER, data.getUsername(),
                                        LIVES, data.getLives(), "deaths", data.getDeaths()), false));
                        }
                    });
                    return 1;
                })
            )
        );
    }

        /**
     * Tab suggestions for /revive: dead players (spectators) first, then everyone else,
     * both groups sorted case-insensitively — mirrors Paper's ReviveCommand.
     */
    private static java.util.List<String> suggestDeadFirst(CommandSourceStack source) {
        java.util.List<String> dead = new java.util.ArrayList<>();
        java.util.List<String> alive = new java.util.ArrayList<>();
        for (ServerPlayer p : source.getServer().getPlayerList().getPlayers()) {
            (p.isSpectator() ? dead : alive).add(p.getScoreboardName());
        }
        dead.sort(String.CASE_INSENSITIVE_ORDER);
        alive.sort(String.CASE_INSENSITIVE_ORDER);
        dead.addAll(alive);
        return dead;
    }

private static void registerReviveCommand(CommandDispatcher<CommandSourceStack> dispatcher, SSoggySoulsMod plugin, DatabaseManager db) {
        dispatcher.register(Commands.literal("revive")
            .requires(source -> source.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER))
            .executes(context -> {
                context.getSource().sendFailure(MessageUtil.get("usage-revive").copy()
                    .withStyle(s -> s.withColor(net.minecraft.ChatFormatting.RED)
                        .withClickEvent(new net.minecraft.network.chat.ClickEvent.SuggestCommand("/revive "))
                        .withHoverEvent(new net.minecraft.network.chat.HoverEvent.ShowText(MessageUtil.get("click-to-autofill").copy().withStyle(net.minecraft.ChatFormatting.GRAY)))));
                return 0;
            })
            .then(Commands.argument(PLAYER, StringArgumentType.word())
                .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                        suggestDeadFirst(context.getSource()), builder))
                .executes(context -> {
                    String targetName = StringArgumentType.getString(context, PLAYER);
                    CommandSourceStack source = context.getSource();

                    if (PermissionUtil.isBlockedByLimboOpSecurity(source)) {
                        PermissionUtil.sendSecurityBlockMessage(source);
                        return 0;
                    }

                    runDbTask(source, () -> executeRevive(targetName, source, db));
                    return 1;
                })
            )
        );
    }

    private static void executeRevive(String targetName, CommandSourceStack source, DatabaseManager db) {
        PlayerData targetData = db.getPlayerByName(targetName);
        if (targetData == null) {
            source.getServer().execute(() ->
                source.sendFailure(MessageUtil.get("revive-not-found", PLAYER, targetName)));
            return;
        }

        if (!targetData.isDead()) {
            source.getServer().execute(() ->
                source.sendFailure(MessageUtil.get("revive-already-alive", PLAYER, targetData.getUsername())));
            return;
        }

        // Same lives as a ritual revive (was defaultLives, making command revives stronger)
        int reviveLives = org.ssoggy.ssoggysouls.util.ConfigManager.getConfig().getOnReviveLives();
        boolean success = db.revivePlayer(targetData.getUuid(), reviveLives);
        if (success) {
            org.ssoggy.ssoggysouls.listener.LimboServerListener.setCachedDead(targetData.getUuid(), false);
        }
        if (success) {
            handleReviveSuccess(targetData, source);
        }
    }

    private static void handleReviveSuccess(PlayerData targetData, CommandSourceStack source) {
        source.getServer().execute(() -> {
            DlcDeaths.clearDeath(targetData.getUuid());
            GhostModeEvents.updateGhostStatus(targetData.getUuid(), false);
            GhostState ghostState = GhostState.getServerState(source.getServer());
            ghostState.removeDeathLocation(targetData.getUuid());
            ghostState.removeDeathHolder(targetData.getUuid());
            ghostState.setDirty();
            HeadDropListener.removeDroppedHeads(targetData.getUuid(), source.getServer());
            source.sendSuccess(() -> MessageUtil.get("admin-revive-success", PLAYER, targetData.getUsername()), true);
            AdminLogger.log(source.getTextName(), "Revived " + targetData.getUsername());

            ServerPlayer targetPlayer = source.getServer().getPlayerList().getPlayer(targetData.getUuid());
            if (targetPlayer != null) {
                targetPlayer.setGameMode(GameType.SURVIVAL);
                MainServerListener.setGhostModeAttributes(targetPlayer, false);
                targetPlayer.sendSystemMessage(MessageUtil.get("revive-success"));
                org.ssoggy.ssoggysouls.util.TitleUtil.show(targetPlayer, "title-revived");
                org.ssoggy.ssoggysouls.util.SoundFxUtil.playRevive(targetPlayer);
            }
            MainServerListener.grantReviveCooldown(targetData.getUuid());
        });
    }

    private static void registerSetLivesCommand(CommandDispatcher<CommandSourceStack> dispatcher, DatabaseManager db) {
        dispatcher.register(Commands.literal("psetlives")
            .requires(source -> source.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER))
            .executes(context -> {
                context.getSource().sendFailure(MessageUtil.get("usage-psetlives").copy()
                    .withStyle(s -> s.withColor(net.minecraft.ChatFormatting.RED)
                        .withClickEvent(new net.minecraft.network.chat.ClickEvent.SuggestCommand("/psetlives "))
                        .withHoverEvent(new net.minecraft.network.chat.HoverEvent.ShowText(MessageUtil.get("click-to-autofill").copy().withStyle(net.minecraft.ChatFormatting.GRAY)))));
                return 0;
            })
            .then(Commands.argument(PLAYER, StringArgumentType.word())
                .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                        org.ssoggy.ssoggysouls.util.DbTasks.sortedNames(context.getSource().getServer().getPlayerNames()), builder))
                .executes(context -> {
                    String targetName = StringArgumentType.getString(context, PLAYER);
                    context.getSource().sendFailure(MessageUtil.get("usage-psetlives-player", PLAYER, targetName).copy()
                        .withStyle(s -> s.withColor(net.minecraft.ChatFormatting.RED)
                            .withClickEvent(new net.minecraft.network.chat.ClickEvent.SuggestCommand("/psetlives " + targetName + " "))
                            .withHoverEvent(new net.minecraft.network.chat.HoverEvent.ShowText(MessageUtil.get("click-to-autofill").copy().withStyle(net.minecraft.ChatFormatting.GRAY)))));
                    return 0;
                })
                .then(Commands.argument(LIVES, IntegerArgumentType.integer(0))
                    .executes(context -> {
                        String targetName = StringArgumentType.getString(context, PLAYER);
                        int lives = IntegerArgumentType.getInteger(context, LIVES);
                        CommandSourceStack source = context.getSource();

                        if (PermissionUtil.isBlockedByLimboOpSecurity(source)) {
                            PermissionUtil.sendSecurityBlockMessage(source);
                            return 0;
                        }

                        runDbTask(source, () -> {
                            PlayerData data = db.getPlayerByName(targetName);
                            if (data == null) {
                                source.getServer().execute(() ->
                                    source.sendFailure(MessageUtil.get("status-not-found", PLAYER, targetName)));
                                return;
                            }
                            if (!db.setLives(data.getUuid(), lives)) {
                                source.getServer().execute(() ->
                                    source.sendFailure(MessageUtil.get("command-error-database")));
                                return;
                            }
                            // No-op unless this is a Limbo server; applies the restriction immediately
                            org.ssoggy.ssoggysouls.listener.LimboServerListener.setCachedDead(data.getUuid(), lives <= 0);
                            source.getServer().execute(() -> {
                                ServerPlayer online = source.getServer().getPlayerList().getPlayer(data.getUuid());
                                if (lives > 0) {
                                    DlcDeaths.clearDeath(data.getUuid());
                                    GhostModeEvents.updateGhostStatus(data.getUuid(), false);
                                    GhostState ghostState = GhostState.getServerState(source.getServer());
                                    ghostState.removeDeathLocation(data.getUuid());
                                    ghostState.removeDeathHolder(data.getUuid());
                                    ghostState.setDirty();
                                    HeadDropListener.removeDroppedHeads(data.getUuid(), source.getServer());
                                    if (online != null) {
                                        MainServerListener.setGhostModeAttributes(online, false);
                                        online.setGameMode(GameType.SURVIVAL);
                                    }
                                } else if (lives == 0) {
                                    GhostModeEvents.updateGhostStatus(data.getUuid(), true);
                                    if (online != null) {
                                        online.setGameMode(GameType.ADVENTURE);
                                        MainServerListener.setGhostModeAttributes(online, true);
                                    }
                                }
                                source.sendSuccess(() -> MessageUtil.get("admin-setlives-success",
                                        PLAYER, data.getUsername(), LIVES, lives), true);
                                AdminLogger.log(source.getTextName(), "Set lives for " + data.getUsername() + " to " + lives);
                            });
                        });
                        return 1;
                    })
                )
            )
        );
    }

    private static void registerAdminLogCommand(CommandDispatcher<CommandSourceStack> dispatcher, SSoggySoulsMod plugin) {
        dispatcher.register(Commands.literal("adminlog")
            .requires(source -> source.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_ADMIN))
            .executes(context -> executeAdminLog(plugin, context.getSource(), 15))
            .then(Commands.argument("lines", IntegerArgumentType.integer(1, 100))
                .executes(context -> executeAdminLog(plugin, context.getSource(), IntegerArgumentType.getInteger(context, "lines"))))
        );
    }

    private static int executeAdminLog(SSoggySoulsMod plugin, CommandSourceStack source, int lines) {
        runDbTask(source, () -> {
                    File logFile = plugin.getDataFolder().toPath().resolve(AdminLogger.LOG_FILE_NAME).toFile();
                    org.ssoggy.ssoggysouls.command.action.AdminLogAction.AdminLogResult result =
                        org.ssoggy.ssoggysouls.command.action.AdminLogAction.execute(logFile, lines);

                    source.getServer().execute(() -> {
                        switch (result.type) {
                            case FILE_NOT_FOUND -> source.sendFailure(MessageUtil.get("adminlog-empty"));
                            case READ_ERROR -> {
                                SSoggySoulsMod.LOGGER.error("Error reading admin log");
                                source.sendFailure(MessageUtil.get("admin-log-read-error"));
                            }
                            case SUCCESS -> {
                                source.sendSystemMessage(net.minecraft.network.chat.Component.empty().append(MessageUtil.getNoPrefix("adminlog-header")).withStyle(net.minecraft.ChatFormatting.RED, net.minecraft.ChatFormatting.BOLD));
                                if (source.isPlayer()) {
                                    for (String line : result.lines) {
                                        source.sendSystemMessage(Component.literal(line).withStyle(s ->
                                            s.withColor(net.minecraft.ChatFormatting.GRAY)
                                             .withClickEvent(new net.minecraft.network.chat.ClickEvent.CopyToClipboard(line))
                                             .withHoverEvent(new net.minecraft.network.chat.HoverEvent.ShowText(net.minecraft.network.chat.Component.empty().append(MessageUtil.getNoPrefix("adminlog-copy-hint")).withStyle(net.minecraft.ChatFormatting.GRAY)))
                                        ));
                                    }
                                } else {
                                    for (String line : result.lines) {
                                        source.sendSystemMessage(Component.literal(line).withStyle(net.minecraft.ChatFormatting.GRAY));
                                    }
                                }
                            }
                        }
                });
        });
        return 1;
    }
}
