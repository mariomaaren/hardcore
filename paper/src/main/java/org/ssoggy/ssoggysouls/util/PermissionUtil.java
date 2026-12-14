package org.ssoggy.ssoggysouls.util;

import java.util.Set;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import org.ssoggy.ssoggysouls.SSoggySouls;

public final class PermissionUtil {

    private PermissionUtil() {
        // Private constructor to prevent instantiation
    }

    /**
     * checks whether a sender should be blocked by limbo-only OP security rules.
     *
     * @param sender the command sender to check
     * @param plugin the plugin instance
     * @return true when the sender should be blocked
     */
    public static boolean isBlockedByLimboOpSecurity(CommandSender sender, SSoggySouls plugin) {
        // If security check is disabled, allow all
        if (!plugin.isLimboOpSecurityEnabled()) {
            return false;
        }

        // Only check players, not console or command blocks
        if (!(sender instanceof Player player)) {
            return false;
        }

        // Only apply security check on Limbo server
        if (!plugin.isLimboServer()) {
            return false;
        }

        // Limbo OP security only targets OP players; for non-OP players, this check does not apply
        // and normal permission checks elsewhere will determine whether they can execute the command.
        if (!player.isOp()) {
            return false;
        }

        // Check if player is in the trusted admins list (by UUID or username)
        Set<String> trustedAdmins = plugin.getLimboTrustedAdmins();
        if (!trustedAdmins.isEmpty()) {
            String playerUuid = player.getUniqueId().toString();
            String playerNameLowercase = player.getName().toLowerCase();
            
            // Check both UUID (exact match) and username (case-insensitive via lowercase)
            if (trustedAdmins.contains(playerUuid) || trustedAdmins.contains(playerNameLowercase)) {
                return false;
            }
        }

        // Player is OP on Limbo server - block unless they have bypass permission
        return !player.hasPermission("ssoggysouls.bypass-limbo-op-security");
    }

    /**
     * sends the limbo OP security block message.
     *
     * @param sender the command sender
     */
    public static void sendSecurityBlockMessage(CommandSender sender) {
        sendSecurityBlockMessage(sender, SSoggySouls.getInstance());
    }

    /**
     * sends the limbo OP security block message and records the blocked attempt
     * in the admin log so moderators can see OP-abuse attempts on Limbo.
     *
     * @param sender the command sender
     * @param plugin the plugin instance (may be null, e.g. in tests — then no log entry)
     */
    public static void sendSecurityBlockMessage(CommandSender sender, SSoggySouls plugin) {
        if (plugin != null) {
            AdminLogger.log(plugin, sender.getName(),
                    "blocked by Limbo OP security check (tried to run an admin/revive command while OP on Limbo)");
        }
        sender.sendMessage(MessageUtil.get("security-limbo-op-blocked"));
        if (sender instanceof Player player) {
            net.kyori.adventure.text.Component message = net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacyAmpersand().deserialize(MessageUtil.getRaw("security-limbo-op-either"))
                    .append(net.kyori.adventure.text.Component.text("/deop", net.kyori.adventure.text.format.NamedTextColor.YELLOW)
                            .clickEvent(net.kyori.adventure.text.event.ClickEvent.suggestCommand("/deop " + player.getName()))
                            .hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(
                                    net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection().deserialize(MessageUtil.getRaw("security-limbo-op-deop-hint")))))
                    .append(net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacyAmpersand().deserialize(MessageUtil.getRaw("security-limbo-op-mid")))
                    .append(net.kyori.adventure.text.Component.text("ssoggysouls.bypass-limbo-op-security", net.kyori.adventure.text.format.NamedTextColor.YELLOW)
                            .clickEvent(net.kyori.adventure.text.event.ClickEvent.copyToClipboard("ssoggysouls.bypass-limbo-op-security"))
                            .hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(
                                    net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection().deserialize(MessageUtil.getRaw("security-limbo-op-perm-hint")))))
                    .append(net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacyAmpersand().deserialize(MessageUtil.getRaw("security-limbo-op-end")));
            player.sendMessage(message);
        } else {
            sender.sendMessage(MessageUtil.get("security-limbo-op-hint"));
        }
    }
}
