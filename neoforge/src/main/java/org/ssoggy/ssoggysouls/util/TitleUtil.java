package org.ssoggy.ssoggysouls.util;

import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerPlayer;

/**
 * Shows big center-screen titles for hardcore death events, so a death is
 * impossible to miss even with chat hidden or busy.
 */
public final class TitleUtil {

    // fade-in / stay / fade-out in ticks
    private static final int FADE_IN = 5;
    private static final int STAY = 60;
    private static final int FADE_OUT = 15;

    private TitleUtil() {
    }

    /**
     * Shows a title built from a message key.
     *
     * @param player       the online player
     * @param key          message key (without prefix)
     * @param replacements placeholder replacements for the message
     */
    public static void show(ServerPlayer player, String key, Object... replacements) {
        player.connection.send(new ClientboundSetTitlesAnimationPacket(FADE_IN, STAY, FADE_OUT));
        player.connection.send(new ClientboundSetTitleTextPacket(MessageUtil.getNoPrefix(key, replacements)));
    }
}
