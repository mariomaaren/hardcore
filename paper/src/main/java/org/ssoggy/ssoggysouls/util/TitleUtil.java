package org.ssoggy.ssoggysouls.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.entity.Player;

import java.time.Duration;

/**
 * Shows big center-screen titles for hardcore death events, so a death is
 * impossible to miss even with chat hidden or busy.
 */
public final class TitleUtil {

    private static final Title.Times DEATH_TIMES = Title.Times.times(
            Duration.ofMillis(250), Duration.ofSeconds(3), Duration.ofMillis(750));

    private TitleUtil() {
    }

    /**
     * Shows a title built from a message key (raw, ampersand codes allowed).
     *
     * @param player       the online player
     * @param key          message key (without prefix)
     * @param replacements placeholder replacements for the message
     */
    public static void show(Player player, String key, Object... replacements) {
        if (!player.isOnline()) return;
        Component text = LegacyComponentSerializer.legacyAmpersand()
                .deserialize(MessageUtil.getRaw(key, replacements));
        player.showTitle(Title.title(text, Component.empty(), DEATH_TIMES));
    }
}
