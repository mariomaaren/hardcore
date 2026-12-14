package org.ssoggy.ssoggysouls.util;

import org.ssoggy.ssoggysouls.SSoggySouls;
import org.ssoggy.ssoggysouls.model.PlayerData;
import org.ssoggy.ssoggysouls.hrm.dlc.util.RPStatic;
import org.ssoggy.ssoggysouls.hrm.dlc.enums.GAMEMODESENUM;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;

public final class PlayerRevivalUtil {

    private PlayerRevivalUtil() {
    }

    /**
     * restores an online spectator to survival and optionally transfers them from
     * limbo.
     *
     * @param plugin the SSoggySouls plugin instance
     * @param data   the player data
     */
    public static void restoreOnlineSpectator(SSoggySouls plugin, PlayerData data) {
        Player target = Bukkit.getPlayer(data.getUuid());

        clearDlcDeathState(plugin, data.getUuid(), data.getUsername());

        if (target != null && target.isOnline() && shouldRestore(target)) {
            executeRevival(plugin, target);
        }
    }

    private static void clearDlcDeathState(SSoggySouls plugin, java.util.UUID uuid, String username) {
        if (RPStatic.DEAD_LOCATIONS != null) {
            RPStatic.DEAD_LOCATIONS.remove(uuid);
        }
        if (RPStatic.DEAD_HOLDERS != null) {
            RPStatic.DEAD_HOLDERS.remove(uuid);
        }
        if (RPStatic.DEAD_STORAGE != null) {
            // YAML persistence: keep it off the main thread
            String uuidStr = uuid.toString();
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                try {
                    RPStatic.DEAD_STORAGE.removeValue(uuidStr, "deathpos");
                    RPStatic.DEAD_STORAGE.removeValue(uuidStr, "deathtime");
                    RPStatic.DEAD_STORAGE.removeValue(uuidStr, "deathholder");
                    RPStatic.DEAD_STORAGE.saveConfig();
                } catch (Exception e) {
                    plugin.getLogger().warning("Failed to clear DLC death state for " + username);
                }
            });
        }
    }

    private static boolean shouldRestore(Player target) {
        if (target.getGameMode() != GameMode.SURVIVAL) return true;
        // GAMEMODESENUM's static init needs the DLC client, which Limbo never creates
        return RPStatic.CLIENT != null && GAMEMODESENUM.getPlayerGameMode(target) == GAMEMODESENUM.GHOSTMODE;
    }

    private static void executeRevival(SSoggySouls plugin, Player target) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (target.isOnline()) {
                if (RPStatic.CLIENT != null) {
                    GAMEMODESENUM.setPlayerGameMode(target, GAMEMODESENUM.SURVIVAL);
                } else {
                    target.setGameMode(GameMode.SURVIVAL);
                }
                target.sendMessage(MessageUtil.get("revive-success"));
                org.ssoggy.ssoggysouls.util.TitleUtil.show(target, "title-revived");
                org.ssoggy.ssoggysouls.util.SoundFxUtil.playRevive(target);
                // Post-revive protection (loaders already did this in /revive; Paper only
                // granted it on HRM-detected revives, leaving admin revives unprotected)
                plugin.getMainServerListener().grantReviveCooldown(target.getUniqueId());
                org.ssoggy.ssoggysouls.util.TabFooterUtil.refresh(plugin, target.getUniqueId());

                if (plugin.isLimboServer()) {
                    scheduleTransfer(plugin, target);
                }
            }
        });
    }

    private static void scheduleTransfer(SSoggySouls plugin, Player target) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (target.isOnline()) {
                ServerTransferUtil.sendToMain(target);
            }
        }, 40L);
    }
}
