package org.ssoggy.ssoggysouls.util;

import net.minecraft.ChatFormatting;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.level.ServerPlayer;

/**
 * Sends the "You died at X Y Z" message with click-to-copy coordinates,
 * matching the Paper build's HeadDropListener behaviour.
 */
public final class DeathFxUtil {

    private DeathFxUtil() {
    }

    public static void sendDeathLocationMessage(ServerPlayer player, GlobalPos deathPos) {
        if (!ConfigManager.getConfig().isDeathLocationMessage()) return;
        var pos = deathPos.pos();
        String coords = pos.getX() + " " + pos.getY() + " " + pos.getZ();
        Component coordsComponent = Component.literal(coords).withStyle(Style.EMPTY
                .withColor(ChatFormatting.YELLOW)
                .withClickEvent(new ClickEvent.CopyToClipboard(coords))
                .withHoverEvent(new HoverEvent.ShowText(
                        Component.empty().append(MessageUtil.getNoPrefix("copy-coords-hint")).withStyle(ChatFormatting.GRAY))));
        player.sendSystemMessage(Component.empty()
                .append(MessageUtil.getNoPrefix("death-location-prefix"))
                .append(coordsComponent)
                .append(MessageUtil.getNoPrefix("death-location-in",
                        "world", deathPos.dimension().identifier().toString())));
    }
}
