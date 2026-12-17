package org.ssoggy.ssoggysouls.listener;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraftforge.event.CommandEvent;
import net.minecraftforge.event.entity.EntityTravelToDimensionEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import org.ssoggy.ssoggysouls.database.DatabaseManager;
import org.ssoggy.ssoggysouls.model.PlayerData;
import org.ssoggy.ssoggysouls.util.ConfigManager;
import org.ssoggy.ssoggysouls.util.MessageUtil;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public class LimboServerListener {

    private static DatabaseManager db;

    private static final java.util.Set<String> WHITELISTED_COMMANDS = java.util.Set.of(
            "/msg", "/tell", "/r", "/reply", "/help", "/list",
            "/pstatus", "/psadmin", "/psa", "/revive", "/psetlives"
    );

    private LimboServerListener() {}

    public static void setDatabase(DatabaseManager database) {
        db = database;
    }

    public static void registerEvents() {
        net.minecraftforge.event.TickEvent.ServerTickEvent.Post.BUS.addListener(LimboServerListener::onServerTick);
        PlayerEvent.PlayerLoggedOutEvent.BUS.addListener(LimboServerListener::onPlayerQuit);
        PlayerEvent.PlayerLoggedInEvent.BUS.addListener(LimboServerListener::onPlayerJoin);
        CommandEvent.BUS.addListener((java.util.function.Predicate<CommandEvent>) LimboServerListener::onCommand);
        LivingAttackEvent.BUS.addListener((java.util.function.Predicate<LivingAttackEvent>) LimboServerListener::onLivingAttack);
        EntityTravelToDimensionEvent.BUS.addListener((java.util.function.Predicate<EntityTravelToDimensionEvent>) LimboServerListener::onEntityTravel);
    }

    // Death status cache. Command/portal/level-change handlers run on the server thread
    // and must not block on a DB round-trip; the cache is filled on join and refreshed
    // asynchronously every few seconds.
    private static final Set<UUID> DEAD_PLAYERS = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final int DEAD_CACHE_REFRESH_TICKS = 100;
    private static final int VOID_CHECK_TICKS = 20;
    // Action-bar reminder for dead players (interval from limboReminderIntervalSeconds)

    private static boolean isCachedDead(UUID uuid) {
        return DEAD_PLAYERS.contains(uuid);
    }

    // Per-player count of authoritative cache writes (join, /psetlives, /revive). A refresh
    // records it before its async read and only applies its result if no write happened
    // meanwhile, so a stale read can't overwrite a newer update.
    private static final java.util.Map<UUID, Long> CACHE_WRITES = new java.util.concurrent.ConcurrentHashMap<>();

    /** Also called by /psetlives and /revive so Limbo restrictions update without waiting for a refresh. */
    public static void setCachedDead(UUID uuid, boolean dead) {
        CACHE_WRITES.compute(uuid, (k, writes) -> {
            applyCachedDead(uuid, dead);
            return writes == null ? 1L : writes + 1;
        });
    }

    private static void applyRefreshedDead(UUID uuid, boolean dead, long writesSeen) {
        CACHE_WRITES.compute(uuid, (k, writes) -> {
            if ((writes == null ? 0L : writes) == writesSeen) {
                applyCachedDead(uuid, dead);
            }
            return writes;
        });
    }

    private static void applyCachedDead(UUID uuid, boolean dead) {
        if (dead) {
            DEAD_PLAYERS.add(uuid);
        } else {
            DEAD_PLAYERS.remove(uuid);
        }
    }

    private static void onLimboTick(MinecraftServer server) {
        int tick = server.getTickCount();
        if (tick % VOID_CHECK_TICKS == 0) {
            rescueFromVoid(server);
        }
        int reminderTicks = ConfigManager.getConfig().getLimboReminderIntervalSeconds() * 20;
        if (reminderTicks > 0 && tick % reminderTicks == 0) {
            sendReminders(server);
        }
        if (db != null && tick % DEAD_CACHE_REFRESH_TICKS == 0) {
            java.util.List<UUID> online = server.getPlayerList().getPlayers().stream().map(ServerPlayer::getUUID).toList();
            if (online.isEmpty()) return;
            CompletableFuture.runAsync(() -> {
                java.util.List<UUID> revived = new java.util.ArrayList<>();
                for (UUID uuid : online) {
                    long writesSeen = CACHE_WRITES.getOrDefault(uuid, 0L);
                    try {
                        // A successful read with no record is a visitor; only a failed read keeps
                        // the last known status (otherwise a fail-closed join would stick forever)
                        PlayerData data = db.getPlayerStrict(uuid);
                        boolean dead = data != null && data.isDead();
                        boolean wasDead = isCachedDead(uuid);
                        applyRefreshedDead(uuid, dead, writesSeen);
                        if (wasDead && !dead) {
                            revived.add(uuid);
                        }
                    } catch (java.sql.SQLException e) {
                        // keep the last known status
                    }
                }
                if (!revived.isEmpty()) {
                    server.execute(() -> releaseRevivedPlayers(server, revived));
                }
            });
        }
    }

    /**
     * A dead Limbo player was revived (from Main, /revive, or the DB): put them back
     * in survival and send them to the Main server, like the Paper LimboCheckTask does.
     */
    /** Action-bar reminder so dead players know they are waiting for a revive, not soft-locked. */
    private static void sendReminders(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (isCachedDead(player.getUUID())) {
                player.sendSystemMessage(MessageUtil.getNoPrefix("limbo-reminder"), true);
            }
        }
    }

    private static void releaseRevivedPlayers(MinecraftServer server, java.util.List<UUID> revived) {
        for (UUID uuid : revived) {
            ServerPlayer player = server.getPlayerList().getPlayer(uuid);
            if (player == null) continue;
            org.ssoggy.ssoggysouls.SSoggySoulsMod.LOGGER.info("Releasing {} from Limbo!", player.getScoreboardName());
            player.setGameMode(GameType.SURVIVAL);
            player.sendSystemMessage(MessageUtil.get("revive-success"));
            org.ssoggy.ssoggysouls.util.TitleUtil.show(player, "title-revived");
            org.ssoggy.ssoggysouls.util.SoundFxUtil.playRevive(player);
            org.ssoggy.ssoggysouls.util.ServerTransferUtil.sendToMain(player);
        }
    }

    /**
     * Limbo cancels all damage for ADVENTURE players, including void damage, so a ghost
     * that falls out of the world would fall forever. Bring them back to the limbo spawn.
     */
    private static void rescueFromVoid(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.gameMode.getGameModeForPlayer() == GameType.ADVENTURE
                    && player.getY() < player.level().getMinY()) {
                ConfigManager.ModConfig cfg = ConfigManager.getConfig();
                Identifier worldId = Identifier.tryParse(cfg.getLimboSpawnWorld());
                ServerLevel limbo = worldId == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, worldId));
                if (limbo != null) {
                    player.teleportTo(limbo, cfg.getLimboSpawnX(), cfg.getLimboSpawnY(), cfg.getLimboSpawnZ(), Set.of(), cfg.getLimboSpawnYaw(), cfg.getLimboSpawnPitch(), true);
                } else {
                    net.minecraft.core.BlockPos spawn = server.getRespawnData().pos();
                    player.teleportTo(server.overworld(), spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5, Set.of(), player.getYRot(), player.getXRot(), true);
                }
                player.resetFallDistance();
            }
        }
    }

    public static void onServerTick(net.minecraftforge.event.TickEvent.ServerTickEvent.Post event) {
        onLimboTick(event.server());
    }

    public static void onPlayerQuit(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) {
        DEAD_PLAYERS.remove(event.getEntity().getUUID());
        CACHE_WRITES.remove(event.getEntity().getUUID());
    }

    private static boolean isWhitelistedCommand(String fullCommand) {
        String clean = fullCommand.trim().toLowerCase(java.util.Locale.ROOT);
        String[] tokens = clean.split("\\s+");
        String command = tokens.length > 0 ? tokens[0] : "";
        return WHITELISTED_COMMANDS.contains(command) || WHITELISTED_COMMANDS.contains("/" + command)
                || isExtraAllowedCommand(command);
    }

    private static boolean isExtraAllowedCommand(String command) {
        return matchesExtraAllowedCommand(command, ConfigManager.getConfig().getLimboAllowedCommands());
    }

    // Pure helper, unit-testable without the loader runtime
    static boolean matchesExtraAllowedCommand(String command, java.util.List<String> extras) {
        if (extras == null) return false;
        for (String extra : extras) {
            if (extra == null) continue;
            String norm = extra.trim().toLowerCase(java.util.Locale.ROOT);
            if (norm.isEmpty()) continue;
            if (!norm.startsWith("/")) norm = "/" + norm;
            if (norm.equals(command) || norm.equals("/" + command)) return true;
        }
        return false;
    }


    public static void onPlayerJoin(PlayerEvent.PlayerLoggedInEvent event) {
        if (db == null || !(event.getEntity() instanceof ServerPlayer player)) return;

        UUID uuid = player.getUUID();
        // Restricted until the lookup answers, so the join window can't be used to escape
        DEAD_PLAYERS.add(uuid);

        CompletableFuture.runAsync(() -> {
            // Missing record = first-time visitor; failed read = keep restricted
            // (as the old isPlayerDead did)
            boolean isDead;
            try {
                PlayerData data = db.getPlayerStrict(uuid);
                isDead = data != null && data.isDead();
            } catch (java.sql.SQLException e) {
                org.ssoggy.ssoggysouls.SSoggySoulsMod.LOGGER.warn("Could not load {} on Limbo join; treating as dead", player.getScoreboardName(), e);
                isDead = true;
            }
            final boolean finalIsDead = isDead;
            setCachedDead(uuid, isDead);

            player.level().getServer().execute(() -> {
                if (finalIsDead) {
                    applyLimboState(player);
                } else {
                    player.setGameMode(GameType.SURVIVAL);
                    player.sendSystemMessage(MessageUtil.get("limbo-welcome-visitor"));
                }
            });
        });
    }

    // Note: on Forge's EventBus 7, boolean-returning listeners on a CancellableEventBus
    // cancel the event by returning true — no setCanceled call exists anymore.
    public static boolean onCommand(CommandEvent event) {
        if (db == null) return false;

        net.minecraft.commands.CommandSourceStack source = event.getContext();
        if (source.getEntity() instanceof ServerPlayer player) {
            String fullCommand = event.getParseResults().commandString();

            if (isCachedDead(player.getUUID())) {
                String cmdToCheck = fullCommand.startsWith("/") ? fullCommand : "/" + fullCommand;
                if (!isWhitelistedCommand(cmdToCheck)) {
                    player.sendSystemMessage(MessageUtil.get("limbo-cannot-leave"));
                    return true; // Cancel command execution
                }
            }
        }
        return false;
    }

    public static boolean onLivingAttack(LivingAttackEvent event) {
        // Cancel at attack time (not LivingDamageEvent) so no hurt flash, knockback, i-frames or armor wear occur
        return event.getEntity() instanceof ServerPlayer player && player.gameMode.getGameModeForPlayer() == GameType.ADVENTURE;
    }

    public static boolean onEntityTravel(EntityTravelToDimensionEvent event) {
        if (db == null) return false;
        if (event.getEntity() instanceof ServerPlayer player) {
            // Allow travel to the Limbo dimension (prevents blocking the initial death teleport)
            ConfigManager.ModConfig cfg = ConfigManager.getConfig();
            Identifier limboId = Identifier.tryParse(cfg.getLimboSpawnWorld());
            if (limboId != null && event.getDimension().identifier().equals(limboId)) return false;

            // Check for bypass permission (parity with Fabric)
            if (player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER)) return false;

            if (player.gameMode.getGameModeForPlayer() == GameType.ADVENTURE && isCachedDead(player.getUUID())) {
                player.sendSystemMessage(MessageUtil.get("limbo-cannot-leave"));
                return true; // Cancel dimension travel
            }
        }
        return false;
    }

    private static void applyLimboState(ServerPlayer player) {
        player.setGameMode(GameType.ADVENTURE);
        player.getInventory().clearContent();
        player.experienceLevel = 0;
        player.experienceProgress = 0;
        player.setHealth(player.getMaxHealth());
        player.getFoodData().setFoodLevel(20);
        player.getFoodData().setSaturation(20f);

        ConfigManager.ModConfig cfg = ConfigManager.getConfig();
        Identifier worldId = Identifier.tryParse(cfg.getLimboSpawnWorld());
        ServerLevel world = worldId == null ? null
                : player.level().getServer().getLevel(ResourceKey.create(Registries.DIMENSION, worldId));
        if (world != null) {
            player.teleportTo(world, cfg.getLimboSpawnX(), cfg.getLimboSpawnY(), cfg.getLimboSpawnZ(), java.util.Set.of(), cfg.getLimboSpawnYaw(), cfg.getLimboSpawnPitch(), true);
        } else {
            // Malformed or missing limbo world: fall back to the overworld spawn instead of crashing
            org.ssoggy.ssoggysouls.SSoggySoulsMod.LOGGER.warn(
                    "Limbo spawn world '{}' is invalid or not loaded; using overworld spawn.", cfg.getLimboSpawnWorld());
            net.minecraft.core.BlockPos spawn = player.level().getServer().getRespawnData().pos();
            player.teleportTo(player.level().getServer().overworld(), spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5,
                    java.util.Set.of(), player.getYRot(), player.getXRot(), true);
        }

        player.sendSystemMessage(MessageUtil.get("limbo-welcome-dead"));
    }
}
