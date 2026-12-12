package org.ssoggy.ssoggysouls.hrm;

import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.ssoggy.ssoggysouls.SSoggySoulsMod;
import org.ssoggy.ssoggysouls.database.DatabaseManager;
import org.ssoggy.ssoggysouls.hrm.dlc.listener.GhostModeEvents;
import org.ssoggy.ssoggysouls.hrm.dlc.shared.DlcDeaths;
import org.ssoggy.ssoggysouls.hrm.dlc.shared.DlcStat;
import org.ssoggy.ssoggysouls.hrm.dlc.shared.DlcStats;
import org.ssoggy.ssoggysouls.hrm.dlc.util.GhostState;
import org.ssoggy.ssoggysouls.listener.MainServerListener;
import org.ssoggy.ssoggysouls.util.ConfigManager;
import org.ssoggy.ssoggysouls.util.MessageUtil;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

public class RevivalStructureListener {

    private static final Map<UUID, GlobalPos> PENDING_REVIVALS = new ConcurrentHashMap<>();

    private RevivalStructureListener() {
        // Utility class
    }

    public static GlobalPos consumePendingRevival(UUID uuid) {
        return PENDING_REVIVALS.remove(uuid);
    }

    public static void register(DatabaseManager db) {
        UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
            if (world.isClientSide() || !(player instanceof ServerPlayer serverPlayer)) {
                return InteractionResult.PASS;
            }

            return handleStructureInteraction(serverPlayer, world, hand, hitResult, db);
        });
    }

    private static InteractionResult handleStructureInteraction(ServerPlayer serverPlayer, Level world, InteractionHand hand,
            BlockHitResult hitResult, DatabaseManager db) {
        if (serverPlayer.isSpectator()) {
            return InteractionResult.PASS;
        }

        ItemStack stack = serverPlayer.getItemInHand(hand);
        if (!stack.is(Items.PLAYER_HEAD)) {
            return InteractionResult.PASS;
        }

        // In-memory ghost cache: no blocking DB query on the server thread per click
        if (GhostModeEvents.isGhost(serverPlayer.getUUID())) {
            return InteractionResult.PASS;
        }

        ResolvableProfile profile = stack.get(DataComponents.PROFILE);
        if (profile == null || profile.partialProfile().id() == null) {
            return InteractionResult.PASS;
        }
        UUID ownerUuid = profile.partialProfile().id();
        // Vanilla places into the clicked block when it is replaceable (grass, snow layer)
        BlockPos clicked = hitResult.getBlockPos();
        BlockPos placedPos = world.getBlockState(clicked).canBeReplaced() ? clicked : clicked.relative(hitResult.getDirection());

        if (!isRitualStructure(world, placedPos)) {
            if (checkIncompleteStructure(world, placedPos)) {
                serverPlayer.sendSystemMessage(MessageUtil.get("revival-structure-incomplete"));
                java.util.List<String> missing = missingStructureParts(world, placedPos);
                if (!missing.isEmpty()) {
                    serverPlayer.sendSystemMessage(MessageUtil.get("revival-structure-missing",
                            "parts", String.join("§7, §e", missing)));
                }
                world.playSound(null, placedPos.getX(), placedPos.getY(), placedPos.getZ(),
                        SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.4f, 2f);
            }
            return InteractionResult.PASS;
        }

        final ItemStack finalStack = stack.copy();
        finalStack.setCount(1);
        if (!serverPlayer.isCreative()) {
            stack.shrink(1);
        }

        triggerRevival(serverPlayer, world, placedPos, ownerUuid, db, finalStack);
        return InteractionResult.SUCCESS;
    }

    private static void triggerRevival(ServerPlayer serverPlayer, Level world, BlockPos placedPos, UUID ownerUuid,
            DatabaseManager db, ItemStack refundedItem) {
        new DlcStats(serverPlayer.getUUID()).incrementStat(DlcStat.RITUAL_STARTED, 1);
        CompletableFuture.runAsync(() -> {
            boolean isDead = db.isPlayerDead(ownerUuid);
            String ownerName = org.ssoggy.ssoggysouls.hrm.dlc.shared.DlcNames.getOrDefault(ownerUuid, "Player");

            if (!isDead) {
                serverPlayer.level().getServer().execute(() -> {
                    sendError(serverPlayer, MessageUtil.get("revive-not-dead", "player", ownerName));
                    world.playSound(null, placedPos.getX(), placedPos.getY(), placedPos.getZ(),
                            SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.4f, 2f);
                    refundHead(serverPlayer, refundedItem);
                });
                return;
            }

            boolean success = db.revivePlayer(ownerUuid, ConfigManager.getConfig().getOnReviveLives());
            if (!success) {
                serverPlayer.level().getServer().execute(() -> {
                    sendError(serverPlayer, MessageUtil.get("command-error-database"));
                    refundHead(serverPlayer, refundedItem);
                });
                return;
            }

            new DlcStats(serverPlayer.getUUID()).incrementStat(DlcStat.RITUAL_COMPLETED, 1);
            new DlcStats(ownerUuid).incrementStat(DlcStat.REVIVES, 1);
            SSoggySoulsMod.LOGGER.info("{} revived {} via ritual structure!", serverPlayer.getScoreboardName(), ownerName);

            serverPlayer.level().getServer().execute(() -> performRevival(world, placedPos, serverPlayer, ownerUuid, ownerName));
        });
    }

    private static void refundHead(ServerPlayer serverPlayer, ItemStack head) {
        if (!serverPlayer.isCreative() && !serverPlayer.getInventory().add(head)) {
            serverPlayer.drop(head, false, net.minecraft.util.Prediction.SERVER_ONLY);
        }
    }

    private static void performRevival(Level world, BlockPos placedPos, ServerPlayer summoner, UUID revivedUuid, String revivedName) {
        breakStructure(world, placedPos);
        DlcDeaths.clearDeath(revivedUuid);
        GhostModeEvents.updateGhostStatus(revivedUuid, false);
        GhostState ghostState = GhostState.getServerState(world.getServer());
        ghostState.removeDeathLocation(revivedUuid);
        ghostState.removeDeathHolder(revivedUuid);
        ghostState.setDirty();

        HeadDropListener.removeDroppedHeads(revivedUuid, world.getServer());

        summoner.sendSystemMessage(MessageUtil.get("admin-revive-success", "player", revivedName, "lives", ConfigManager.getConfig().getOnReviveLives()));
        summoner.sendSystemMessage(MessageUtil.get("revive-from-limbo", "player", revivedName));

        world.players().forEach(p -> {
            if (!p.getUUID().equals(summoner.getUUID())) {
                p.sendSystemMessage(MessageUtil.get("revive-broadcast", "player", summoner.getScoreboardName(), "target", revivedName));
            }
        });

        if (ConfigManager.getConfig().isRitualLightningStrike()) {
            LightningBolt lightning = new LightningBolt(net.minecraft.world.entity.EntityTypes.LIGHTNING_BOLT, world);
            lightning.setPos(Vec3.atCenterOf(placedPos));
            lightning.setVisualOnly(true);
            world.addFreshEntity(lightning);
        }

        ServerPlayer revivedPlayer = world.getServer().getPlayerList().getPlayer(revivedUuid);
        if (revivedPlayer != null) {
            restoreAtStructure(revivedPlayer, (ServerLevel) world, placedPos);
        } else {
            PENDING_REVIVALS.put(revivedUuid, GlobalPos.of(world.dimension(), placedPos));
            SSoggySoulsMod.LOGGER.info("{} is offline; revival effects will be applied on next login.", revivedName);
        }
    }

    public static void restoreAtStructure(ServerPlayer revived, ServerLevel world, BlockPos spawnPos) {
        org.ssoggy.ssoggysouls.listener.MainServerListener.grantReviveCooldown(revived.getUUID());
        revived.teleportTo(world, spawnPos.getX() + 0.5, spawnPos.getY(), spawnPos.getZ() + 0.5, java.util.Set.of(), 0, 0, true);
        revived.setGameMode(GameType.SURVIVAL);
        MainServerListener.setGhostModeAttributes(revived, false);
        revived.sendSystemMessage(MessageUtil.get("revive-success"));
        org.ssoggy.ssoggysouls.util.TitleUtil.show(revived, "title-revived");
        org.ssoggy.ssoggysouls.util.SoundFxUtil.playRevive(revived);

        revived.removeAllEffects();
        int resistanceTicks = ConfigManager.getConfig().getReviveResistanceTicks();
        if (resistanceTicks > 0) {
            revived.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, resistanceTicks, 4, false, true));
        }
        int glowingTicks = ConfigManager.getConfig().getReviveGlowingTicks();
        if (glowingTicks > 0) {
            revived.addEffect(new MobEffectInstance(MobEffects.GLOWING, glowingTicks, 0, false, true));
        }

        if (ConfigManager.getConfig().isRitualTotemEffect()) {
            revived.level().playSound(null, revived.getX(), revived.getY(), revived.getZ(), SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 1.0f, 1.0f);
            world.broadcastEntityEvent(revived, EntityEvent.PROTECTED_FROM_DEATH);
        }
    }

    // Blocks are consumed without drops: the ritual's cost (e.g. the ore block) must not be refunded.
    private static void breakStructure(Level world, BlockPos headPos) {
        breakCorners(world, headPos);
        breakCenter(world, headPos);
        breakEdges(world, headPos);
        breakBase(world, headPos);
    }

    private static void breakCorners(Level world, BlockPos headPos) {
        int[][] corners = {{-1, -1}, {1, -1}, {-1, 1}, {1, 1}};
        for (int[] offset : corners) {
            int x = offset[0];
            int z = offset[1];
            BlockPos flowerPos = headPos.offset(x, -1, z);
            if (isFlower(world, flowerPos.getX(), flowerPos.getY(), flowerPos.getZ())) {
                world.destroyBlock(flowerPos, false);
            }
            BlockPos soulSandPos = headPos.offset(x, -2, z);
            if (isSoulSand(world, soulSandPos.getX(), soulSandPos.getY(), soulSandPos.getZ())) {
                world.destroyBlock(soulSandPos, false);
            }
        }
    }

    private static void breakCenter(Level world, BlockPos headPos) {
        BlockPos center = headPos.below();
        if (isFence(world, center.getX(), center.getY(), center.getZ())) {
            world.destroyBlock(center, false);
        }
    }

    private static void breakEdges(Level world, BlockPos headPos) {
        int[][] edges = {{0, -1}, {-1, 0}, {1, 0}, {0, 1}};
        for (int[] offset : edges) {
            BlockPos stairPos = headPos.offset(offset[0], -2, offset[1]);
            if (isStair(world, stairPos.getX(), stairPos.getY(), stairPos.getZ())) {
                world.destroyBlock(stairPos, false);
            }
        }
    }

    private static void breakBase(Level world, BlockPos headPos) {
        if (!ConfigManager.getConfig().isLeaveStructureBase()) {
            for (int x = -1; x <= 1; x++) {
                for (int z = -1; z <= 1; z++) {
                    BlockPos basePos = headPos.offset(x, -2, z);
                    // Re-check: the structure was validated before the async DB call, so a
                    // block swapped in meanwhile must not be deleted without a drop.
                    if (isOre(world, basePos.getX(), basePos.getY(), basePos.getZ())
                            || isSoulSand(world, basePos.getX(), basePos.getY(), basePos.getZ())
                            || isStair(world, basePos.getX(), basePos.getY(), basePos.getZ())) {
                        world.destroyBlock(basePos, false);
                    }
                }
            }
        }
    }

    private static void sendError(ServerPlayer player, Component msg) {
        player.sendSystemMessage(msg);
    }

    private static boolean isRitualStructure(Level world, BlockPos headPos) {
        int hx = headPos.getX();
        int hy = headPos.getY();
        int hz = headPos.getZ();

        if (!isFence(world, hx, hy - 1, hz)) return false;
        if (!isOre(world, hx, hy - 2, hz)) return false;

        int by = hy - 2;
        if (!isSoulSand(world, hx - 1, by, hz - 1)) return false;
        if (!isSoulSand(world, hx + 1, by, hz - 1)) return false;
        if (!isSoulSand(world, hx - 1, by, hz + 1)) return false;
        if (!isSoulSand(world, hx + 1, by, hz + 1)) return false;

        if (!isStair(world, hx, by, hz - 1)) return false;
        if (!isStair(world, hx - 1, by, hz)) return false;
        if (!isStair(world, hx + 1, by, hz)) return false;
        if (!isStair(world, hx, by, hz + 1)) return false;

        int my = hy - 1;
        if (!isFlower(world, hx - 1, my, hz - 1)) return false;
        if (!isFlower(world, hx + 1, my, hz - 1)) return false;
        if (!isFlower(world, hx - 1, my, hz + 1)) return false;
        return isFlower(world, hx + 1, my, hz + 1);
    }

    /** Human-readable names of the ritual parts that are missing at the given head position. */
    private static java.util.List<String> missingStructureParts(Level world, BlockPos headPos) {
        int hx = headPos.getX();
        int hy = headPos.getY();
        int hz = headPos.getZ();
        java.util.List<String> missing = new java.util.ArrayList<>();

        if (!isFence(world, hx, hy - 1, hz)) missing.add("fence under the head");
        if (!isOre(world, hx, hy - 2, hz)) missing.add("ore block under the fence");

        int by = hy - 2;
        if (!isSoulSand(world, hx - 1, by, hz - 1) || !isSoulSand(world, hx + 1, by, hz - 1)
                || !isSoulSand(world, hx - 1, by, hz + 1) || !isSoulSand(world, hx + 1, by, hz + 1)) {
            missing.add("soul sand corners");
        }
        if (!isStair(world, hx, by, hz - 1) || !isStair(world, hx - 1, by, hz)
                || !isStair(world, hx + 1, by, hz) || !isStair(world, hx, by, hz + 1)) {
            missing.add("stair edges");
        }
        int my = hy - 1;
        if (!isFlower(world, hx - 1, my, hz - 1) || !isFlower(world, hx + 1, my, hz - 1)
                || !isFlower(world, hx - 1, my, hz + 1) || !isFlower(world, hx + 1, my, hz + 1)) {
            missing.add("flowers on the corners");
        }
        return missing;
    }

    private static boolean checkIncompleteStructure(Level world, BlockPos headPos) {
        int hx = headPos.getX();
        int hy = headPos.getY();
        int hz = headPos.getZ();

        int score = 0;
        if (isFence(world, hx, hy - 1, hz)) score += 3;
        if (isOre(world, hx, hy - 2, hz)) score += 2;

        for (int i = -1; i <= 1; i++) {
            for (int k = -1; k <= 1; k++) {
                if (isOre(world, hx + i, hy - 2, hz + k) || isSoulSand(world, hx + i, hy - 2, hz + k)
                        || isStair(world, hx + i, hy - 2, hz + k))
                    score++;
            }
        }
        return score >= 6;
    }

    private static boolean isBlockInTagList(BlockState state, java.util.List<String> tags) {
        Identifier id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        String name = id.getPath().toUpperCase(java.util.Locale.ROOT);
        return tags.contains(name);
    }

    private static boolean isOre(Level world, int x, int y, int z) {
        return isBlockInTagList(world.getBlockState(new BlockPos(x, y, z)), ConfigManager.getConfig().getOreBlockTag());
    }

    private static boolean isFlower(Level world, int x, int y, int z) {
        return isBlockInTagList(world.getBlockState(new BlockPos(x, y, z)), ConfigManager.getConfig().getFlowerBlockTag());
    }

    private static boolean isFence(Level world, int x, int y, int z) {
        return isBlockInTagList(world.getBlockState(new BlockPos(x, y, z)), ConfigManager.getConfig().getFenceBlockTag());
    }

    private static boolean isSoulSand(Level world, int x, int y, int z) {
        return isBlockInTagList(world.getBlockState(new BlockPos(x, y, z)), ConfigManager.getConfig().getSoulSandBlockTag());
    }

    private static boolean isStair(Level world, int x, int y, int z) {
        return isBlockInTagList(world.getBlockState(new BlockPos(x, y, z)), ConfigManager.getConfig().getStairBlockTag());
    }
}
