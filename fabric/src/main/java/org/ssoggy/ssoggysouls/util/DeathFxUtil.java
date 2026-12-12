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
                        Component.literal("Click to copy coordinates").withStyle(ChatFormatting.GRAY))));
        player.sendSystemMessage(Component.literal("You died at ")
                .withStyle(ChatFormatting.GRAY)
                .append(coordsComponent)
                .append(Component.literal(" in " + deathPos.dimension().identifier())
                        .withStyle(ChatFormatting.GRAY)));
    }
}
