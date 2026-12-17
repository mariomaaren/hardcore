package org.ssoggy.ssoggysouls.listener;

import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameType;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import org.ssoggy.ssoggysouls.database.DatabaseManager;
import org.ssoggy.ssoggysouls.util.UpdateChecker;
import org.ssoggy.ssoggysouls.hrm.HeadDropListener;
import org.ssoggy.ssoggysouls.hrm.dlc.util.GhostState;
import org.ssoggy.ssoggysouls.hrm.dlc.shared.DlcDeaths;
import org.ssoggy.ssoggysouls.hrm.dlc.shared.DlcServices;
import org.ssoggy.ssoggysouls.hrm.dlc.shared.DlcNames;
import org.ssoggy.ssoggysouls.hrm.dlc.shared.DlcStat;
import org.ssoggy.ssoggysouls.hrm.dlc.shared.DlcStats;
import org.ssoggy.ssoggysouls.model.PlayerData;
import org.ssoggy.ssoggysouls.util.ConfigManager;
import org.ssoggy.ssoggysouls.util.MessageUtil;
import org.ssoggy.ssoggysouls.util.ServerTransferUtil;
import org.ssoggy.ssoggysouls.util.TitleUtil;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ServerLifecycleListener {

    private static final int GHOST_MODE_DARKNESS_DURATION_TICKS = 60;

    // Deaths whose DB outcome is still being resolved. Respawns during that window are
    // left to finishDeath, which applies ghost state to whichever entity is current.
    private static final Set<UUID> DEATH_PENDING = ConcurrentHashMap.newKeySet();

    private static final ExecutorService DB_EXECUTOR = Executors.newCachedThreadPool(r -> {
        Thread thread = new Thread(r, "SSoggySouls-DB-IO");
        thread.setDaemon(true);
        return thread;
    });

    private ServerLifecycleListener() {
        // Utility class
    }

    private static DatabaseManager db;

    public static void setDatabase(DatabaseManager database) {
        db = database;
    }

    public static void registerEvents() {
        net.minecraftforge.event.server.ServerStoppingEvent.BUS.addListener(ServerLifecycleListener::onServerStopping);
        PlayerEvent.PlayerLoggedInEvent.BUS.addListener(ServerLifecycleListener::onPlayerJoin);
        PlayerEvent.PlayerLoggedOutEvent.BUS.addListener(ServerLifecycleListener::onPlayerQuit);
        LivingDeathEvent.BUS.addListener(ServerLifecycleListener::onPlayerDeath);
        PlayerEvent.PlayerRespawnEvent.BUS.addListener(ServerLifecycleListener::onPlayerRespawn);
    }

    public static void onServerStopping(net.minecraftforge.event.server.ServerStoppingEvent event) {
        // Flush queued DLC storage writes so nothing is lost on shutdown
        DlcServices.shutdown();
        if (db != null) {
            db.shutdown(); // close the connection pool so SQLite WAL is checkpointed
        }
    }

    public static void onPlayerJoin(PlayerEvent.PlayerLoggedInEvent event) {
        if (db == null || !(event.getEntity() instanceof ServerPlayer)) return;
        ServerPlayer player = (ServerPlayer) event.getEntity();
        UpdateChecker.notifyPlayerIfUpdateAvailable(player);
        UUID uuid = player.getUUID();
        String name = player.getScoreboardName();
        MinecraftServer server = player.level().getServer();

        CompletableFuture.runAsync(() -> loadOnJoin(server, uuid, name), DB_EXECUTOR);
    }

    private static final long JOIN_RETRY_SECONDS = 5L;

    private static void loadOnJoin(MinecraftServer server, UUID uuid, String name) {
        PlayerData data;
        try {
            data = db.getPlayerStrict(uuid);
        } catch (java.sql.SQLException e) {
            // A failed read is not a first join: creating a record would overwrite the real one
            org.ssoggy.ssoggysouls.SSoggySoulsMod.LOGGER.warn("Could not load {} on join; retrying in {}s", name, JOIN_RETRY_SECONDS, e);
            CompletableFuture.runAsync(() -> {
                if (server.getPlayerList().getPlayer(uuid) != null) loadOnJoin(server, uuid, name);
            }, CompletableFuture.delayedExecutor(JOIN_RETRY_SECONDS, java.util.concurrent.TimeUnit.SECONDS, DB_EXECUTOR));
            return;
        }

        final boolean isNewPlayer = data == null;
        if (data == null) {
            long graceMs = ConfigManager.parseGracePeriod(ConfigManager.getConfig().getGracePeriod());
            data = PlayerData.createNew(uuid, name,
                    ConfigManager.getConfig().getDefaultLives(), graceMs);
            db.savePlayer(data);
        } else {
            // Targeted updates only: a full-row save here could overwrite a revive
            // or extra life written by another server/thread in the meantime.
            if (!Objects.equals(data.getUsername(), name)) {
                db.setUsername(uuid, name);
            }
            pauseGracePeriodForOffline(data, uuid);
        }
        DlcNames.cache(uuid, name);

        final PlayerData finalData = data;
        server.execute(() -> handleJoinSync(server, uuid, finalData, isNewPlayer));
    }

    /** Grace period does not tick while offline (matches the Paper implementation). */
    private static void pauseGracePeriodForOffline(PlayerData data, UUID uuid) {
        long lastSeen = data.getLastSeen();
        if (lastSeen <= 0) return;
        long now = System.currentTimeMillis();
        if (data.getGraceUntil() > lastSeen && now > lastSeen) {
            long adjusted = data.getGraceUntil() + (now - lastSeen);
            data.setGraceUntil(adjusted);
            db.setGraceUntil(uuid, adjusted);
        }
        data.setLastSeen(0L);
        db.setLastSeen(uuid, 0L);
    }

    private static void handleJoinSync(MinecraftServer server, UUID uuid, PlayerData data, boolean isNewPlayer) {
        ServerPlayer player = server.getPlayerList().getPlayer(uuid);
        if (player == null) return;

        if (isNewPlayer) {
            if (ConfigManager.getConfig().isWelcomeMessage()) {
                player.sendSystemMessage(MessageUtil.get("first-join-welcome",
                        "player", player.getScoreboardName(), "lives", data.getLives()));
            }
            if (data.getGraceUntil() > 0) {
                long graceMs = ConfigManager.parseGracePeriod(ConfigManager.getConfig().getGracePeriod());
                player.sendSystemMessage(MessageUtil.get("grace-remaining",
                        "time_remaining", data.getGraceTimeRemaining(graceMs)));
            }
        }

        if (!isNewPlayer && ConfigManager.getConfig().isJoinStatusMessage()) {
            long graceMs = ConfigManager.parseGracePeriod(ConfigManager.getConfig().getGracePeriod());
            if (data.isDead()) {
                player.sendSystemMessage(MessageUtil.get("status-other-dead",
                        "player", data.getUsername(),
                        "time", data.getLastDeath() > 0
                                ? new java.text.SimpleDateFormat("MMM d, HH:mm").format(new java.util.Date(data.getLastDeath()))
                                : MessageUtil.getRawString("admin-info-never"),
                        "deaths", data.getDeaths()));
            } else if (data.isInGracePeriod(graceMs)) {
                player.sendSystemMessage(MessageUtil.get("status-self-grace",
                        "lives", data.getLives(),
                        "time_remaining", data.getGraceTimeRemaining(graceMs), "deaths", data.getDeaths()));
            } else {
                player.sendSystemMessage(MessageUtil.get("status-self", "lives", data.getLives(), "deaths", data.getDeaths()));
            }
        }

        GlobalPos pending = org.ssoggy.ssoggysouls.hrm.RevivalStructureListener.consumePendingRevival(uuid);
        if (pending != null) {
            setGhostModeAttributes(player, false);
            ServerLevel targetWorld = server.getLevel(pending.dimension());
            org.ssoggy.ssoggysouls.hrm.RevivalStructureListener.restoreAtStructure(player, targetWorld != null ? targetWorld : player.level(), pending.pos());
            return;
        }

        // Set synchronously from the loaded data so interaction guards that read the
        // ghost cache can't race the separate async cache fill on join.
        org.ssoggy.ssoggysouls.hrm.dlc.listener.GhostModeEvents.updateGhostStatus(uuid, data.isDead());
        if (data.isDead()) {
            if (ConfigManager.getConfig().isSendToLimboOnDeath()) {
                player.sendSystemMessage(MessageUtil.get("death-sending-to-limbo"));
                org.ssoggy.ssoggysouls.util.TitleUtil.show(player, "title-final-death");
                org.ssoggy.ssoggysouls.util.SoundFxUtil.playFinalDeath(player);
                ServerTransferUtil.sendToLimbo(player);
                return;
            }

            boolean alreadyGhost = player.gameMode.getGameModeForPlayer() == GameType.ADVENTURE;
            player.setGameMode(GameType.ADVENTURE);
            // Always re-apply: invisibility is not persisted, so a relogging ghost
            // (already in ADVENTURE) would otherwise become visible.
            setGhostModeAttributes(player, true);
            if (!alreadyGhost) {
                player.sendSystemMessage(MessageUtil.get("ghost-mode-active"));
                org.ssoggy.ssoggysouls.util.TitleUtil.show(player, "title-final-death");
                org.ssoggy.ssoggysouls.util.SoundFxUtil.playFinalDeath(player);
            }
        } else if (player.gameMode.getGameModeForPlayer() == GameType.ADVENTURE && player.isPermanentlyInvulnerable()) {
            // Only undo ghost state (marked by our persisted permanent invulnerability;
            // isInvulnerable() also covers post-join spawn protection); leave
            // players an admin deliberately put in ADVENTURE alone.
            player.setGameMode(GameType.SURVIVAL);
            setGhostModeAttributes(player, false);
        }
    }

    public static void onPlayerQuit(PlayerEvent.PlayerLoggedOutEvent event) {
        if (db == null || !(event.getEntity() instanceof ServerPlayer)) return;
        ServerPlayer player = (ServerPlayer) event.getEntity();
        UUID uuid = player.getUUID();
        // Quitting at the death screen must not leave a stale pending marker behind
        DEATH_PENDING.remove(uuid);
        long now = System.currentTimeMillis();
        org.ssoggy.ssoggysouls.util.DbTasks.runDbLogged("setLastSeen", () -> db.setLastSeen(uuid, now));
    }

    public static void onPlayerDeath(LivingDeathEvent event) {
        if (db == null || !(event.getEntity() instanceof ServerPlayer)) return;
        ServerPlayer player = (ServerPlayer) event.getEntity();
        UUID uuid = player.getUUID();
        MinecraftServer server = player.level().getServer();
        ServerPlayer killer = event.getSource().getEntity() instanceof ServerPlayer serverPlayer && serverPlayer != player
                ? serverPlayer : null;
        // Snapshot now: by the time the DB answers the player may have respawned elsewhere
        GlobalPos deathPos = GhostState.reachableDeathPos(player.level(), player.blockPosition());
        DEATH_PENDING.add(uuid);

        CompletableFuture.runAsync(() -> resolveDeath(server, player, deathPos, killer), DB_EXECUTOR);
    }

    private static final long DEATH_RETRY_SECONDS = 5L;

    /**
     * Async part of the death flow. A failed DB read is retried (the death stays pending,
     * so an early respawn keeps waiting) rather than being treated as "no record", which
     * would silently drop the death.
     */
    private static void resolveDeath(MinecraftServer server, ServerPlayer player, GlobalPos deathPos, ServerPlayer killer) {
        UUID uuid = player.getUUID();
        PlayerData data;
        try {
            data = db.getPlayerStrict(uuid);
        } catch (java.sql.SQLException e) {
            org.ssoggy.ssoggysouls.SSoggySoulsMod.LOGGER.warn("Could not load {} to resolve their death; retrying in {}s",
                    player.getScoreboardName(), DEATH_RETRY_SECONDS, e);
            CompletableFuture.runAsync(() -> resolveDeath(server, player, deathPos, killer),
                    CompletableFuture.delayedExecutor(DEATH_RETRY_SECONDS, java.util.concurrent.TimeUnit.SECONDS, DB_EXECUTOR));
            return;
        }

        int remaining = 0;
        boolean inReviveCooldown = data != null && isInReviveCooldown(uuid);
        boolean inGrace = data != null
                && data.isInGracePeriod(ConfigManager.parseGracePeriod(ConfigManager.getConfig().getGracePeriod()));
        if (inGrace) {
            long graceMillis = ConfigManager.parseGracePeriod(ConfigManager.getConfig().getGracePeriod());
            String remainingTime = data.getGraceTimeRemaining(graceMillis);
            server.execute(() -> {
                ServerPlayer p = server.getPlayerList().getPlayer(uuid);
                if (p != null) p.sendSystemMessage(MessageUtil.get("grace-remaining", "time_remaining", remainingTime));
            });
        }
        if (inReviveCooldown) {
            server.execute(() -> {
                ServerPlayer p = server.getPlayerList().getPlayer(uuid);
                if (p != null) p.sendSystemMessage(MessageUtil.get("death-cooldown"));
            });
        }
        if (data == null || inReviveCooldown || inGrace) {
            data = null;
        } else {
            // Atomic guarded decrement: a concurrent revive (from Limbo) wins over this
            // death instead of a full-row save clobbering it.
            long deathTime = System.currentTimeMillis();
            remaining = db.decrementLifeIfAlive(uuid, deathTime);
            if (remaining < 0) {
                data = null; // already dead or revived concurrently: no life lost
            } else {
                data.setLives(remaining);
                data.setDead(remaining <= 0);
                data.setLastDeath(deathTime);
                new DlcStats(uuid).incrementStat(DlcStat.DEATHS, 1);
                if (killer != null) {
                    DlcNames.cache(killer.getUUID(), killer.getScoreboardName());
                    new DlcStats(killer.getUUID()).incrementStat(DlcStat.KILLS, 1);
                }
            }
        }

        final PlayerData finalData = data;
        final int finalRemaining = remaining;
        server.execute(() -> finishDeath(server, player, deathPos, finalData, finalRemaining));
    }

    /**
     * Applies the death outcome on the server thread. {@code deadEntity} is only used for
     * identity (profile/name); state changes go to the player's current entity, which is a
     * new object if they already respawned.
     */
    private static void finishDeath(MinecraftServer server, ServerPlayer deadEntity, GlobalPos deathPos,
                                    PlayerData data, int remaining) {
        UUID uuid = deadEntity.getUUID();
        DEATH_PENDING.remove(uuid);
        if (data == null) return; // grace period / unknown player: no life lost

        ServerPlayer current = server.getPlayerList().getPlayer(uuid);
        if (current != null) {
            org.ssoggy.ssoggysouls.util.DeathFxUtil.sendDeathLocationMessage(current, deathPos);
        }
        if (!data.isDead()) {
            if (current != null) {
                current.sendSystemMessage(MessageUtil.get(remaining == 1 ? "death-last-life" : "death-life-lost", "lives", remaining));
                TitleUtil.show(current, remaining == 1 ? "title-last-life" : "title-life-lost", "lives", remaining);
            }
            return;
        }

        // Drop the head in every mode (Paper does too), otherwise players sent to Limbo
        // could never be revived by ritual.
        if (ConfigManager.getConfig().isDropHeads()) {
            ServerLevel deathLevel = server.getLevel(deathPos.dimension());
            HeadDropListener.triggerHeadDrop(deadEntity, deathLevel != null ? deathLevel : server.overworld(), deathPos.pos());
        }

        if (ConfigManager.getConfig().isSendToLimboOnDeath()) {
            if (current != null) {
                current.sendSystemMessage(MessageUtil.get("death-sending-to-limbo"));
                TitleUtil.show(current, "title-final-death");
                org.ssoggy.ssoggysouls.util.SoundFxUtil.playFinalDeath(current);
                ServerTransferUtil.sendToLimbo(current);
            }
            return;
        }

        org.ssoggy.ssoggysouls.hrm.dlc.listener.GhostModeEvents.updateGhostStatus(uuid, true);
        GhostState state = GhostState.getServerState(server);
        state.setDeathLocation(uuid, deathPos);
        state.setDirty();
        DlcDeaths.recordDeath(
                uuid,
                deadEntity.getScoreboardName(),
                deathPos.dimension().identifier().toString(),
                deathPos.pos().getX(),
                deathPos.pos().getY(),
                deathPos.pos().getZ()
        );

        if (current != null) {
            current.setGameMode(GameType.ADVENTURE);
            setGhostModeAttributes(current, true);
            current.sendSystemMessage(MessageUtil.get("death-now-ghost"));
            TitleUtil.show(current, "title-final-death");
            org.ssoggy.ssoggysouls.util.SoundFxUtil.playFinalDeath(current);
        }
    }

    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (db == null || !(event.getEntity() instanceof ServerPlayer)) return;
        ServerPlayer player = (ServerPlayer) event.getEntity();
        UUID uuid = player.getUUID();
        // finishDeath will ghost the new entity once the outcome is known
        if (DEATH_PENDING.contains(uuid)) return;

        MinecraftServer server = player.level().getServer();
        org.ssoggy.ssoggysouls.util.DbTasks.runDbLogged("respawn dead check", () -> {
            if (db.isPlayerDead(uuid)) {
                server.execute(() -> {
                    ServerPlayer current = server.getPlayerList().getPlayer(uuid);
                    if (current != null) handleRespawnSync(current);
                });
            }
        });
    }

    private static void handleRespawnSync(ServerPlayer player) {
        if (ConfigManager.getConfig().isSendToLimboOnDeath()) {
            player.sendSystemMessage(MessageUtil.get("death-sending-to-limbo"));
            org.ssoggy.ssoggysouls.util.TitleUtil.show(player, "title-final-death");
            org.ssoggy.ssoggysouls.util.SoundFxUtil.playFinalDeath(player);
            ServerTransferUtil.sendToLimbo(player);
            return;
        }

        player.setGameMode(GameType.ADVENTURE);
        setGhostModeAttributes(player, true);
    }

    public static void setGhostModeAttributes(ServerPlayer player, boolean isGhost) {
        player.setInvisible(isGhost);
        player.setPermanentlyInvulnerable(isGhost);
        player.getAbilities().mayfly = false;
        player.getAbilities().flying = false;
        player.onUpdateAbilities();

        if (isGhost) {
            player.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                    net.minecraft.world.effect.MobEffects.DARKNESS, GHOST_MODE_DARKNESS_DURATION_TICKS, 0, false, false));
        }
    }
    // Post-revive protection: deaths within reviveCooldownSeconds of a revive cost no life
    private static final java.util.Map<UUID, Long> REVIVE_COOLDOWNS = new java.util.concurrent.ConcurrentHashMap<>();

    public static void grantReviveCooldown(UUID uuid) {
        int seconds = ConfigManager.getConfig().getReviveCooldownSeconds();
        if (seconds > 0) {
            REVIVE_COOLDOWNS.put(uuid, System.currentTimeMillis() + seconds * 1000L);
        }
    }

    public static boolean isInReviveCooldown(UUID uuid) {
        Long until = REVIVE_COOLDOWNS.get(uuid);
        if (until == null) return false;
        if (System.currentTimeMillis() >= until) {
            REVIVE_COOLDOWNS.remove(uuid);
            return false;
        }
        return true;
    }

    /** Remaining post-revive protection in seconds (0 when none is active). */
    public static long getReviveCooldownRemainingSeconds(UUID uuid) {
        Long until = REVIVE_COOLDOWNS.get(uuid);
        if (until == null) return 0L;
        long remainingMs = until - System.currentTimeMillis();
        if (remainingMs <= 0) {
            REVIVE_COOLDOWNS.remove(uuid);
            return 0L;
        }
        return (remainingMs + 999L) / 1000L;
    }

}
