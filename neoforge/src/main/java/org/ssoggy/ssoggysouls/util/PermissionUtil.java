package org.ssoggy.ssoggysouls.util;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.ChatFormatting;

public final class PermissionUtil extends PermissionHelper {
    private PermissionUtil() {}

    private static final net.minecraft.server.permissions.Permission BYPASS_LIMBO_OP_SECURITY =
            net.minecraft.server.permissions.Permission.Atom.create("ssoggysouls.bypass-limbo-op-security");

    public static boolean isBlockedByLimboOpSecurity(CommandSourceStack source) {
        ConfigManager.ModConfig config = ConfigManager.getConfig();
        if (!config.isLimboOpSecurityCheck()) return false;
        if (!config.isLimboServer()) return false;
        if (!source.isPlayer()) return false;
        if (!source.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER)) return false;

        ServerPlayer player = source.getPlayer();
        if (player == null) return false;

        if (isTrustedAdmin(player.getUUID().toString(), player.getScoreboardName().toLowerCase(java.util.Locale.ROOT), config.getLimboTrustedAdmins())) {
            return false;
        }

        // Vanilla permission atom so permission plugins on Forge/NeoForge can grant the
        // bypass, matching Fabric (fabric-permissions-api) and Paper (Bukkit hasPermission).
        if (source.permissions().hasPermission(BYPASS_LIMBO_OP_SECURITY)) {
            return false;
        }

        return true;
    }

    public static void sendSecurityBlockMessage(CommandSourceStack source) {
        source.sendFailure(MessageUtil.get("security-limbo-op-blocked"));
        if (source.isPlayer()) {
            MutableComponent message = Component.empty().append(MessageUtil.getNoPrefix("security-limbo-op-either"));
            message.append(Component.literal("/deop").withStyle(style -> style
                    .withColor(ChatFormatting.YELLOW)
                    .withClickEvent(new ClickEvent.SuggestCommand("/deop " + source.getPlayer().getScoreboardName()))
                    .withHoverEvent(new HoverEvent.ShowText(Component.empty().append(MessageUtil.getNoPrefix("security-limbo-op-deop-hint")).withStyle(ChatFormatting.GRAY)))));
            message.append(MessageUtil.getNoPrefix("security-limbo-op-mid"));
            message.append(Component.literal("ssoggysouls.bypass-limbo-op-security").withStyle(style -> style
                    .withColor(ChatFormatting.YELLOW)
                    .withClickEvent(new ClickEvent.CopyToClipboard("ssoggysouls.bypass-limbo-op-security"))
                    .withHoverEvent(new HoverEvent.ShowText(Component.empty().append(MessageUtil.getNoPrefix("security-limbo-op-perm-hint")).withStyle(ChatFormatting.GRAY)))));
            message.append(MessageUtil.getNoPrefix("security-limbo-op-end"));
            source.sendFailure(message);
        } else {
            source.sendFailure(MessageUtil.get("security-limbo-op-hint"));
        }
    }
}
