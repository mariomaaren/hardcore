package org.ssoggy.ssoggysouls.util;

import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import org.ssoggy.ssoggysouls.SSoggySouls;
import org.ssoggy.ssoggysouls.model.PlayerData;

/**
 * Shows each player their own lives count in the tab-list footer (Paper only;
 * the loaders have no per-player footer API without packets).
 * <p>
 * All Bukkit API calls are marshalled onto the main thread; {@link #refresh} is
 * safe to call from async command/DB threads.
 */
public final class TabFooterUtil {

    private TabFooterUtil() {}

    /**
     * Re-reads the player's record and updates their tab-list footer.
     * If the feature is disabled, any footer we set earlier is cleared.
     */
    public static void refresh(SSoggySouls plugin, UUID uuid) {
        if (!plugin.isTabLivesFooterEnabled()) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                Player p = Bukkit.getPlayer(uuid);
                if (p != null && p.isOnline()) p.setPlayerListFooter(null);
            });
            return;
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            PlayerData data = plugin.getDatabaseManager().getPlayer(uuid);
            if (data == null) return;
            Bukkit.getScheduler().runTask(plugin, () -> {
                Player online = Bukkit.getPlayer(uuid);
                if (online == null || !online.isOnline() || !plugin.isTabLivesFooterEnabled()) return;
                online.setPlayerListFooter(footer(plugin, data.getLives(), data.isDead(), data.getDeaths()));
            });
        });
    }

    /** Applies the current setting to every online player (used after /psadmin reload). */
    public static void refreshAll(SSoggySouls plugin) {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (plugin.isTabLivesFooterEnabled()) {
                refresh(plugin, p.getUniqueId());
            } else {
                p.setPlayerListFooter(null);
            }
        }
    }

    private static String footer(SSoggySouls plugin, int lives, boolean dead, int deaths) {
        String raw = dead
                ? MessageUtil.getNoPrefix("tab-footer-dead", "deaths", deaths)
                : MessageUtil.getNoPrefix("tab-footer-alive", "lives", lives, "max", plugin.getMaxLives(), "deaths", deaths);
        // legacy String overload takes section-sign color codes directly
        return MessageUtil.colorize(raw);
    }
}
