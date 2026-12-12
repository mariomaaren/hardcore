/*
RevivePlus by Cera and Jakeccz
Copyright (C) 2026 Commune

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.

This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
GNU General Public License for more details.

You should have received a copy of the GNU General Public License
along with RevivePlus.  If not, see <https://www.gnu.org/licenses/>
 */

package org.ssoggy.ssoggysouls.hrm.dlc.commands;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.TabCompleter;
import java.util.List;
import org.ssoggy.ssoggysouls.hrm.dlc.enums.SOCIALENUM;
import org.ssoggy.ssoggysouls.hrm.dlc.enums.COMMANDOUTPUTENUM;
import org.ssoggy.ssoggysouls.hrm.dlc.util.RPCommandOutput;
import org.ssoggy.ssoggysouls.hrm.dlc.util.RPSocial;
import org.ssoggy.ssoggysouls.hrm.dlc.util.RPStatic;
import org.ssoggy.ssoggysouls.hrm.dlc.util.RPUtil;
import org.ssoggy.ssoggysouls.hrm.dlc.util.Pair;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.Collections;
import org.ssoggy.ssoggysouls.util.TabCompleteUtil;
import org.ssoggy.ssoggysouls.util.MessageUtil;

public class ObituariesCommand implements CommandExecutor, TabCompleter {
    private static final long DEFAULT_TRUSTED_OBITUARY_DELAY_MINUTES = 60L;
    private static final long DEFAULT_FRIENDS_OBITUARY_DELAY_MINUTES = 600L;
    private static final long DEFAULT_PUBLIC_OBITUARY_DELAY_MINUTES = 3600L;

    @Override
    public boolean onCommand(@NotNull CommandSender cmdSender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!(cmdSender instanceof Player)) {
            cmdSender.sendMessage(MessageUtil.get("command-only-players"));
            return true;
        }
        Player player = (Player) cmdSender;

        // Optional target: /deathlist <player> shows only that player's death(s)
        UUID targetFilter = null;
        if (args.length >= 1) {
            org.bukkit.entity.Player online = org.bukkit.Bukkit.getPlayerExact(args[0].trim());
            if (online != null) {
                targetFilter = online.getUniqueId();
            } else {
                // Cache-only lookup: never block the main thread on a Mojang request here
                String wanted = args[0].trim();
                for (Map.Entry<UUID, String> entry : RPUtil.getAllUsernamesFromCache(
                        (uuid, name) -> name != null && name.equalsIgnoreCase(wanted)).entrySet()) {
                    targetFilter = entry.getKey();
                    break;
                }
            }
            if (targetFilter == null) {
                RPCommandOutput notFound = new RPCommandOutput();
                notFound.success = COMMANDOUTPUTENUM.FALSE;
                notFound.message = "Could not find player '" + net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().escapeTags(args[0].trim()) + "'.";
                cmdSender.sendRichMessage(notFound.toString());
                return true;
            }
        }

        final UUID finalTargetFilter = targetFilter;
        final Player finalPlayer = player;
        // Username resolution can hit the Mojang API on a cache miss — never on the main thread
        org.bukkit.Bukkit.getScheduler().runTaskAsynchronously(RPStatic.CLIENT, () -> {
            RPCommandOutput result = buildDeathList(finalPlayer, finalTargetFilter);
            org.bukkit.Bukkit.getScheduler().runTask(RPStatic.CLIENT,
                    () -> cmdSender.sendRichMessage(result.toString()));
        });
        return true;
    }

    private static RPCommandOutput buildDeathList(Player player, UUID targetFilter) {
        RPCommandOutput result = new RPCommandOutput();
        FileConfiguration config = RPStatic.CLIENT.getConfig();

        long trustedAfterMin = getObituaryDelayMinutes(config, "trusted-obituary-after", DEFAULT_TRUSTED_OBITUARY_DELAY_MINUTES);
        long friendsAfterMin = getObituaryDelayMinutes(config, "friends-obituary-after", DEFAULT_FRIENDS_OBITUARY_DELAY_MINUTES);
        long publicAfterMin = getObituaryDelayMinutes(config, "public-obituary-after", DEFAULT_PUBLIC_OBITUARY_DELAY_MINUTES);

        String headerText = targetFilter != null ? "Deaths of the requested player" : "Here is a list of all currently visible deaths (public, trusted, or your own)";
        StringBuilder deathListBuilder = new StringBuilder(headerText);
        for (Map.Entry<UUID, Pair<Location, Instant>> death : RPStatic.DEAD_LOCATIONS.entrySet()) {
            Pair<Location, Instant> deathDetails = death.getValue();
            if (deathDetails == null) continue;

            Location deathLocation = deathDetails.getLeft();
            Instant deathTime = deathDetails.getRight();
            if (deathLocation == null || deathTime == null) continue;

            World world = deathLocation.getWorld();
            String worldName = world != null ? world.getName() : "Unknown";

            UUID uuid = death.getKey();
            if (targetFilter != null && !uuid.equals(targetFilter)) continue;
            boolean isOwnDeath = uuid.equals(player.getUniqueId());
            SOCIALENUM relationship = new RPSocial(uuid).getRelationTo(player.getUniqueId());

            Instant now = Instant.now();
            if (isOwnDeath
                    || deathTime.isBefore(now.minusSeconds(publicAfterMin * 60))
                    || (relationship == SOCIALENUM.FRIENDS && deathTime.isBefore(now.minusSeconds(friendsAfterMin * 60)))
                    || (relationship == SOCIALENUM.TRUSTED && deathTime.isBefore(now.minusSeconds(trustedAfterMin * 60)))) {
                String username = RPUtil.getUsernameFromCache(uuid);
                String coords = deathLocation.getBlockX() + " " + deathLocation.getBlockY() + " " + deathLocation.getBlockZ();
                String escapedUsername = username != null ? net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().escapeTags(username) : "Unknown";
                deathListBuilder.append("\n<click:suggest_command:'/pstatus ").append(escapedUsername).append("'>")
                        .append("<hover:show_text:'<gray>Click to check player status</gray>'>")
                        .append("<gold><bold>").append(escapedUsername).append("</bold></gold>")
                        .append("</hover></click>")
                        .append("<gray> has died at </gray>")
                        .append("<click:copy_to_clipboard:'").append(coords).append("'>")
                        .append("<hover:show_text:'<gray>Click to copy coordinates</gray>'>")
                        .append("<gold><bold>X").append(deathLocation.getBlockX())
                        .append(" Y").append(deathLocation.getBlockY())
                        .append(" Z").append(deathLocation.getBlockZ())
                        .append("</bold></gold>")
                        .append("</hover></click>")
                        .append("<gray> in the </gray><gold><bold>")
                        .append(net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().escapeTags(worldName))
                        .append("</bold></gold>");
            }
        }

        if (deathListBuilder.length() <= headerText.length()) {
            result.success = COMMANDOUTPUTENUM.FALSE;
            result.message = "There are no public deaths currently.";
        } else {
            result.success = COMMANDOUTPUTENUM.TRUE;
            result.message = deathListBuilder.toString();
        }
        return result;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (args.length <= 1) {
            return TabCompleteUtil.getOnlinePlayerNames(args.length > 0 ? args[0] : "");
        }
        return Collections.emptyList();
    }

    private static long getObituaryDelayMinutes(FileConfiguration config, String key, long fallback) {
        String hrmPath = "hrm." + key;
        if (config.contains(hrmPath)) {
            return config.getLong(hrmPath);
        }
        return config.getLong(key, fallback);
    }
}
