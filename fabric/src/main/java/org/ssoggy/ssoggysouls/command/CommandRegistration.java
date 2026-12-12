package org.ssoggy.ssoggysouls.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import org.ssoggy.ssoggysouls.SSoggySoulsMod;
import org.ssoggy.ssoggysouls.database.DatabaseManager;
import org.ssoggy.ssoggysouls.hrm.HeadDropListener;
import org.ssoggy.ssoggysouls.hrm.dlc.command.DlcCommandRegistration;
import org.ssoggy.ssoggysouls.hrm.dlc.listener.GhostModeEvents;
import org.ssoggy.ssoggysouls.hrm.dlc.shared.DlcDeaths;
import org.ssoggy.ssoggysouls.hrm.dlc.util.GhostState;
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

    private CommandRegistration() {
        // Utility class
    }

    public static void register(SSoggySoulsMod plugin, DatabaseManager db) {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            registerStatusCommand(dispatcher, db);
            registerReviveCommand(dispatcher, plugin, db);
            registerSetLivesCommand(dispatcher, db);
            registerAdminLogCommand(dispatcher, plugin);
            registerLimboTravelCommands(dispatcher, db);
            registerSetLimboSpawnCommand(dispatcher);
            DlcCommandRegistration.register(dispatcher, db);
        });
    }

    /**
     * /limbo (visit Limbo from Main) and /leavelimbo + /hub (return from Limbo),
     * mirroring the Paper plugin's VisitLimboCommand/LeaveLimboCommand.
     */
    private static void registerLimboTravelCommands(CommandDispatcher<CommandSourceStack> dispatcher, DatabaseManager db) {
        dispatcher.register(Commands.literal("limbo")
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
                CompletableFuture.runAsync(() -> {
                    boolean dead = db.isPlayerDead(player.getUUID());
                    source.getServer().execute(() -> {
                        if (dead) {
                            source.sendFailure(MessageUtil.get("limbo-visit-already-dead"));
                        } else {
                            player.sendSystemMessage(MessageUtil.get("limbo-visit-going"));
                            org.ssoggy.ssoggysouls.util.ServerTransferUtil.sendToLimbo(player);
                        }
                    });
                }, DB_EXECUTOR);
                return 1;
            })
        );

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
                    CompletableFuture.runAsync(() -> {
                        boolean dead = db.isPlayerDead(player.getUUID());
                        source.getServer().execute(() -> {
                            if (dead) {
                                source.sendFailure(MessageUtil.get("limbo-cannot-leave"));
                            } else {
                                player.sendSystemMessage(MessageUtil.get("limbo-leaving"));
                                org.ssoggy.ssoggysouls.util.ServerTransferUtil.sendToMain(player);
                            }
                        });
                    }, DB_EXECUTOR);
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

                CompletableFuture.runAsync(() -> {
                    PlayerData data = db.getPlayer(player.getUUID());
                    if (data != null) {
                        source.getServer().execute(() ->
                            source.sendSuccess(() -> MessageUtil.get("status-self", LIVES, data.getLives()), false));
                    }
                }, DB_EXECUTOR);
                return 1;
            })
            .then(Commands.argument(PLAYER, StringArgumentType.word())
                .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                        context.getSource().getServer().getPlayerNames(), builder))
                .executes(context -> {
                    String targetName = StringArgumentType.getString(context, PLAYER);
                    CommandSourceStack source = context.getSource();

                    CompletableFuture.runAsync(() -> {
                        PlayerData data = db.getPlayerByName(targetName);
                        if (data == null) {
                            source.getServer().execute(() ->
                                source.sendFailure(MessageUtil.get("status-not-found", PLAYER, targetName)));
                            return;
                        }

                        if (data.isDead()) {
                            source.getServer().execute(() ->
                                source.sendSuccess(() -> MessageUtil.get("status-other-dead", PLAYER, data.getUsername()), false));
                        } else {
                            source.getServer().execute(() ->
                                source.sendSuccess(() -> MessageUtil.get("status-other-alive",
                                        PLAYER, data.getUsername(),
                                        LIVES, data.getLives()), false));
                        }
                    }, DB_EXECUTOR);
                    return 1;
                })
            )
        );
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
                        context.getSource().getServer().getPlayerNames(), builder))
                .executes(context -> {
                    String targetName = StringArgumentType.getString(context, PLAYER);
                    CommandSourceStack source = context.getSource();

                    if (PermissionUtil.isBlockedByLimboOpSecurity(source)) {
                        PermissionUtil.sendSecurityBlockMessage(source);
                        return 0;
                    }

                    CompletableFuture.runAsync(() -> executeRevive(targetName, source, db), DB_EXECUTOR);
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
            }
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
                        context.getSource().getServer().getPlayerNames(), builder))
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

                        CompletableFuture.runAsync(() -> {
                            PlayerData data = db.getPlayerByName(targetName);
                            if (data == null) {
                                source.getServer().execute(() ->
                                    source.sendFailure(MessageUtil.get("status-not-found", PLAYER, targetName)));
                                return;
                            }
                            if (!db.setLives(data.getUuid(), lives)) {
                                source.getServer().execute(() ->
                                    source.sendFailure(Component.literal("Failed to update lives for " + data.getUsername() + ". Check console.")));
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
                        }, DB_EXECUTOR);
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
        CompletableFuture.runAsync(() -> {
                    File logFile = plugin.getDataFolder().toPath().resolve(AdminLogger.LOG_FILE_NAME).toFile();
                    org.ssoggy.ssoggysouls.command.action.AdminLogAction.AdminLogResult result =
                        org.ssoggy.ssoggysouls.command.action.AdminLogAction.execute(logFile, lines);

                    source.getServer().execute(() -> {
                        switch (result.type) {
                            case FILE_NOT_FOUND -> source.sendFailure(Component.literal("No admin logs found."));
                            case READ_ERROR -> {
                                SSoggySoulsMod.LOGGER.error("Error reading admin log");
                                source.sendFailure(MessageUtil.get("admin-log-read-error"));
                            }
                            case SUCCESS -> {
                                source.sendSystemMessage(Component.literal("--- Recent Admin Logs ---").withStyle(net.minecraft.ChatFormatting.RED, net.minecraft.ChatFormatting.BOLD));
                                if (source.isPlayer()) {
                                    for (String line : result.lines) {
                                        source.sendSystemMessage(Component.literal(line).withStyle(s ->
                                            s.withColor(net.minecraft.ChatFormatting.GRAY)
                                             .withClickEvent(new net.minecraft.network.chat.ClickEvent.CopyToClipboard(line))
                                             .withHoverEvent(new net.minecraft.network.chat.HoverEvent.ShowText(Component.literal("Click to copy log entry").withStyle(net.minecraft.ChatFormatting.GRAY)))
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
        }, DB_EXECUTOR);
        return 1;
    }
}
