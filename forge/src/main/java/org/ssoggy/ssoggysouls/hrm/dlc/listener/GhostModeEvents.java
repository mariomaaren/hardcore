package org.ssoggy.ssoggysouls.hrm.dlc.listener;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.item.ItemTossEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import org.ssoggy.ssoggysouls.database.DatabaseManager;
import org.ssoggy.ssoggysouls.hrm.dlc.util.GhostState;
import org.ssoggy.ssoggysouls.hrm.dlc.shared.GhostRestrictionLogic;
import org.ssoggy.ssoggysouls.model.PlayerData;
import org.ssoggy.ssoggysouls.util.ConfigManager;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

public class GhostModeEvents {

    private static final Set<UUID> GHOST_CACHE = ConcurrentHashMap.newKeySet();
    // Throttles the leash feedback (sound/particles/chat) so a ghost held out of bounds
    // every tick is not spammed 20x/s; the teleport itself still runs every tick.
    private static final Map<UUID, Long> LAST_LEASH_FEEDBACK_MS = new ConcurrentHashMap<>();
    private static final long LEASH_FEEDBACK_INTERVAL_MS = 2000L;
    private static DatabaseManager db;

    private GhostModeEvents() {}

    public static void register(DatabaseManager database) {
        db = database;
        PlayerEvent.PlayerLoggedInEvent.BUS.addListener(GhostModeEvents::onPlayerJoin);
        PlayerEvent.PlayerLoggedOutEvent.BUS.addListener(GhostModeEvents::onPlayerQuit);
        PlayerInteractEvent.RightClickBlock.BUS.addListener(
                (java.util.function.Predicate<PlayerInteractEvent.RightClickBlock>) GhostModeEvents::onRightClickBlock);
        PlayerInteractEvent.RightClickItem.BUS.addListener(
                (java.util.function.Predicate<PlayerInteractEvent.RightClickItem>) GhostModeEvents::onRightClickItem);
        AttackEntityEvent.BUS.addListener(
                (java.util.function.Predicate<AttackEntityEvent>) GhostModeEvents::onAttackEntity);
        ItemTossEvent.BUS.addListener(
                (java.util.function.Predicate<ItemTossEvent>) GhostModeEvents::onItemToss);
        PlayerInteractEvent.EntityInteractSpecific.BUS.addListener(
                (java.util.function.Predicate<PlayerInteractEvent.EntityInteractSpecific>) GhostModeEvents::onInteractEntity);
        TickEvent.ServerTickEvent.Post.BUS.addListener(GhostModeEvents::onServerTick);
    }

    public static void onPlayerJoin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!ConfigManager.getConfig().isHrmEnabled()) return;

        if (db == null || !(event.getEntity() instanceof ServerPlayer player)) return;
        UUID uuid = player.getUUID();
        
        CompletableFuture.runAsync(() -> {
            PlayerData data = db.getPlayer(uuid);
            boolean isDead = data != null && data.isDead();
            player.level().getServer().execute(() -> {
                if (isDead) {
                    GHOST_CACHE.add(uuid);
                } else {
                    GHOST_CACHE.remove(uuid);
                    LAST_LEASH_FEEDBACK_MS.remove(uuid);
                }
            });
        });
    }

    public static void onPlayerQuit(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!ConfigManager.getConfig().isHrmEnabled()) return;

        if (event.getEntity() instanceof ServerPlayer player) {
            GHOST_CACHE.remove(player.getUUID());

            LAST_LEASH_FEEDBACK_MS.remove(player.getUUID());
        }
    }

    // Note: on Forge's EventBus 7, boolean-returning listeners on a CancellableEventBus
    // cancel the event by returning true — there is no setCanceled method anymore.
    public static boolean onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!ConfigManager.getConfig().isHrmEnabled()) return false;
        return isGhost(event.getEntity());
    }

    public static boolean onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (!ConfigManager.getConfig().isHrmEnabled()) return false;
        return isGhost(event.getEntity());
    }

    public static boolean onAttackEntity(AttackEntityEvent event) {
        if (!ConfigManager.getConfig().isHrmEnabled()) return false;
        return isGhost(event.getEntity());
    }

    public static boolean onItemToss(ItemTossEvent event) {
        if (!ConfigManager.getConfig().isHrmEnabled()) return false;
        return isGhost(event.getPlayer());
    }

    public static boolean onInteractEntity(PlayerInteractEvent.EntityInteractSpecific event) {
        if (!ConfigManager.getConfig().isHrmEnabled()) return false;

        if (isGhost(event.getEntity())) {
            if (event.getEntity() instanceof ServerPlayer serverPlayer) {
                serverPlayer.setCamera(event.getTarget());
            }
            return true;
        }
        return false;
    }

    private static long tickCounter = 0;

    public static void onServerTick(TickEvent.ServerTickEvent.Post event) {
        if (!ConfigManager.getConfig().isHrmEnabled()) return;

        tickCounter++;
        int reminderSeconds = ConfigManager.getConfig().getLimboReminderIntervalSeconds();
        // On a Limbo server the Limbo tick already sends this reminder; don't double up
        boolean remind = reminderSeconds > 0 && !ConfigManager.getConfig().isLimboServer()
                && tickCounter % (reminderSeconds * 20L) == 0;

        for (UUID uuid : GHOST_CACHE) {
            ServerPlayer player = event.server().getPlayerList().getPlayer(uuid);
            if (player != null) {
                enforceGhostRestrictions(player);
                if (remind) {
                    // Action-bar reminder so dead players know they are waiting for a revive
                    player.sendSystemMessage(org.ssoggy.ssoggysouls.util.MessageUtil.getNoPrefix("limbo-reminder"), true);
                }
            }
        }
    }

    private static void enforceGhostRestrictions(ServerPlayer player) {
        UUID uuid = player.getUUID();
        GhostState state = GhostState.getServerState(player.level().getServer());

        if (state.getDeathHolder(uuid) != null) {
            return;
        }

        BlockPos deathPos = state.getDeathLocation(uuid);
        if (deathPos == null) {
            return;
        }

        // Death positions carry their dimension; without it a ghost who died in the
        // Nether would be pinned to the same coordinates in the Overworld.
        net.minecraft.server.level.ServerLevel deathLevel = (net.minecraft.server.level.ServerLevel) player.level();
        net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> deathDimension = state.getDeathDimension(uuid);
        if (deathDimension != null) {
            net.minecraft.server.level.ServerLevel stored = player.level().getServer().getLevel(deathDimension);
            if (stored != null) {
                deathLevel = stored;
            }
        }
        if (deathPos.getY() < deathLevel.getMinY()) {
            net.minecraft.core.GlobalPos safe = GhostState.reachableDeathPos(deathLevel, deathPos);
            state.setDeathLocation(uuid, safe);
            return;
        }

        BlockPos currentPos = player.blockPosition();
        double maxDistance = ConfigManager.getConfig().getSpectatorHeadRestrictRadius();

        if (deathLevel != player.level()
                || GhostRestrictionLogic.isOutOfBounds(deathPos.getX(), deathPos.getY(), deathPos.getZ(),
                currentPos.getX(), currentPos.getY(), currentPos.getZ(), maxDistance)) {
            applyTeleportFeedback(player, deathLevel, deathPos);
        }
    }

    private static void applyTeleportFeedback(ServerPlayer player, net.minecraft.server.level.ServerLevel deathLevel, BlockPos deathPos) {
        player.teleportTo(deathLevel, deathPos.getX() + 0.5, deathPos.getY(), deathPos.getZ() + 0.5, java.util.Set.of(), player.getYRot(), player.getXRot(), true);

        long feedbackNow = System.currentTimeMillis();
        Long lastFeedback = LAST_LEASH_FEEDBACK_MS.get(player.getUUID());
        if (lastFeedback != null && feedbackNow - lastFeedback < LEASH_FEEDBACK_INTERVAL_MS) {
            return; // already teleported above; skip the noisy feedback this tick
        }
        LAST_LEASH_FEEDBACK_MS.put(player.getUUID(), feedbackNow);
        
        player.connection.send(new ClientboundSoundPacket(
                net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.CHORUS_FRUIT_TELEPORT), SoundSource.PLAYERS,
                player.getX(), player.getY(), player.getZ(),
                1.0f, 1.0f, player.level().getRandom().nextLong()
        ));
        
        if (ConfigManager.getConfig().isGhostModeParticles()) {
            ((ServerLevel) player.level()).sendParticles(player,
                    net.minecraft.core.particles.PowerParticleOption.create(ParticleTypes.DRAGON_BREATH, 1.0f),
                    true, false,
                    deathPos.getX() + 0.5, (double) deathPos.getY(), deathPos.getZ() + 0.5,
                    50, 0.0, 1.0, 0.0, 0.2);
        }
        
        player.sendSystemMessage(net.minecraft.network.chat.Component.empty().append(org.ssoggy.ssoggysouls.util.MessageUtil.get("ghost-leash-warning")).withStyle(net.minecraft.ChatFormatting.GRAY), true);
    }

    public static void updateGhostStatus(UUID uuid, boolean isDead) {
        if (isDead) GHOST_CACHE.add(uuid);
        else GHOST_CACHE.remove(uuid);
 LAST_LEASH_FEEDBACK_MS.remove(uuid);
    }

    public static boolean isGhost(UUID uuid) {
        return GHOST_CACHE.contains(uuid);
    }

    public static boolean isGhost(Player player) {
        return player != null && GHOST_CACHE.contains(player.getUUID());
    }
}
