package org.ssoggy.ssoggysouls.util;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * Config-gated sound effects for the hardcore death/revive moments
 * (deathSound / reviveSound in the mod config).
 */
public final class SoundFxUtil {

    private SoundFxUtil() {
    }

    /** Dramatic sound when a player loses their final life. */
    public static void playFinalDeath(ServerPlayer player) {
        if (!ConfigManager.getConfig().isDeathSound()) return;
        player.connection.send(new ClientboundSoundPacket(
                BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.WITHER_DEATH), SoundSource.PLAYERS,
                player.getX(), player.getY(), player.getZ(),
                1.0f, 0.6f, player.level().getRandom().nextLong()
        ));
    }

    /** Sound when a dead player is revived. */
    public static void playRevive(ServerPlayer player) {
        if (!ConfigManager.getConfig().isReviveSound()) return;
        player.connection.send(new ClientboundSoundPacket(
                BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.PLAYER_LEVELUP), SoundSource.PLAYERS,
                player.getX(), player.getY(), player.getZ(),
                1.0f, 1.2f, player.level().getRandom().nextLong()
        ));
    }
}
