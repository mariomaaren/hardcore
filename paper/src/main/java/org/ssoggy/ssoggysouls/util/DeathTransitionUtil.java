package org.ssoggy.ssoggysouls.util;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import org.ssoggy.ssoggysouls.SSoggySouls;

import java.util.UUID;

/**
 * Applies the in-game "this player is now dead" transition for players whose lives
 * were set to 0 outside the normal death flow (e.g. /psadmin kill, /psetlives <player> 0).
 */
public final class DeathTransitionUtil {

    private DeathTransitionUtil() {
    }

    /**
     * Puts an online player into their dead state according to the configured death mode.
     * Must be called on the main thread.
     *
     * @param plugin the plugin instance
     * @param target the online player who is now dead
     */
    public static void applyDeathTransition(SSoggySouls plugin, Player target) {
        if (!target.isOnline()) return;

        // Already on Limbo: apply the same dead state a dead player gets on join
        if (plugin.isLimboServer() && plugin.getLimboServerListener() != null) {
            plugin.getLimboServerListener().markDead(target);
            return;
        }

        if (plugin.isSingleServerMode()) {
            target.setGameMode(GameMode.SPECTATOR);
            trackSpectator(plugin, target);
            target.sendMessage(MessageUtil.get("death-now-spectator"));
            org.ssoggy.ssoggysouls.util.TitleUtil.show(target, "title-final-death");
            org.ssoggy.ssoggysouls.util.SoundFxUtil.playFinalDeath(target);
            return;
        }

        String deathMode = plugin.getDeathMode();
        switch (deathMode) {
            case SSoggySouls.MODE_SPECTATOR -> {
                target.setGameMode(GameMode.SPECTATOR);
                trackSpectator(plugin, target);
                target.sendMessage(MessageUtil.get("death-now-spectator"));
                org.ssoggy.ssoggysouls.util.TitleUtil.show(target, "title-final-death");
                org.ssoggy.ssoggysouls.util.SoundFxUtil.playFinalDeath(target);
            }
            case SSoggySouls.MODE_HYBRID -> {
                target.setGameMode(GameMode.SPECTATOR);
                trackSpectator(plugin, target);
                // Use hybrid-specific warning message with timeout info (consistent with normal death flow)
                int timeout = plugin.getHybridTimeoutSeconds();
                String timeoutStr = formatTime(timeout);
                target.sendMessage(MessageUtil.get("death-hybrid-warning",
                        "timeout", timeoutStr));
                org.ssoggy.ssoggysouls.util.TitleUtil.show(target, "title-final-death");
                org.ssoggy.ssoggysouls.util.SoundFxUtil.playFinalDeath(target);

                // Schedule the hybrid timeout and register it for proper cancellation
                UUID targetUuid = target.getUniqueId();
                BukkitTask task = Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    // Remove from tracking when task executes
                    plugin.getMainServerListener().cancelHybridTransfer(targetUuid);
                    if (target.isOnline()) {
                        target.sendMessage(MessageUtil.get("death-sent-to-limbo"));
                        org.ssoggy.ssoggysouls.util.TitleUtil.show(target, "title-final-death");
                        org.ssoggy.ssoggysouls.util.SoundFxUtil.playFinalDeath(target);
                        ServerTransferUtil.sendToLimbo(target);
                    }
                }, Math.max(1, plugin.getHybridTimeoutSeconds()) * 20L);

                // Register task with MainServerListener so it can be cancelled if player is revived
                plugin.getMainServerListener().registerHybridTransfer(targetUuid, task);
            }
            default -> {
                if (plugin.isSpectatorOnDeath()) {
                    target.setGameMode(GameMode.SPECTATOR);
                    trackSpectator(plugin, target);
                }
                target.sendMessage(MessageUtil.get("death-sent-to-limbo"));
                org.ssoggy.ssoggysouls.util.TitleUtil.show(target, "title-final-death");
                org.ssoggy.ssoggysouls.util.SoundFxUtil.playFinalDeath(target);
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (target.isOnline()) {
                        ServerTransferUtil.sendToLimbo(target);
                    }
                }, plugin.getSendToLimboDelayTicks());
            }
        }
    }

    /**
     * Registers a player with the revive-check task so a later revive (from the DB,
     * another server, or an admin command) restores them even though they never went
     * through the normal death flow.
     */
    private static void trackSpectator(SSoggySouls plugin, Player target) {
        if (plugin.getMainServerListener() != null) {
            plugin.getMainServerListener().trackSpectatorForReviveCheck(target.getUniqueId());
        }
    }

    public static String formatTime(int seconds) {
        if (seconds >= 3600) {
            return (seconds / 3600) + "h " + ((seconds % 3600) / 60) + "m";
        }
        if (seconds >= 60) {
            return (seconds / 60) + "m " + (seconds % 60) + "s";
        }
        return seconds + "s";
    }
}
