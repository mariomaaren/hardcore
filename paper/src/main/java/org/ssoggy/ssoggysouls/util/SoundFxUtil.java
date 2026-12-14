package org.ssoggy.ssoggysouls.util;

import org.bukkit.Sound;
import org.bukkit.entity.Player;

import org.ssoggy.ssoggysouls.SSoggySouls;

/**
 * Config-gated sound effects for the hardcore death/revive moments
 * (hrm.death-sound / hrm.revive-sound in config.yml).
 */
public final class SoundFxUtil {

    private SoundFxUtil() {
    }

    /** Dramatic sound when a player loses their final life. */
    public static void playFinalDeath(Player player) {
        SSoggySouls plugin = SSoggySouls.getInstance();
        if (plugin != null && plugin.isHrmDeathSound() && player.isOnline()) {
            player.playSound(player.getLocation(), Sound.ENTITY_WITHER_DEATH, 1.0f, 0.6f);
        }
    }

    /** Sound when a dead player is revived. */
    public static void playRevive(Player player) {
        SSoggySouls plugin = SSoggySouls.getInstance();
        if (plugin != null && plugin.isHrmReviveSound() && player.isOnline()) {
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.2f);
        }
    }
}
