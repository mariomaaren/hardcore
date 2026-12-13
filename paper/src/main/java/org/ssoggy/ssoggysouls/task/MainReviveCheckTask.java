package org.ssoggy.ssoggysouls.task;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import org.ssoggy.ssoggysouls.SSoggySouls;
import org.ssoggy.ssoggysouls.util.MessageUtil;

// pings the db on main server for spectators who've been revived externally and then restores em to survival

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class MainReviveCheckTask extends BukkitRunnable {

    private static final String PERM_BYPASS = "ssoggysouls.bypass";

    private final SSoggySouls plugin;
    private final Set<UUID> trackedSpectators = ConcurrentHashMap.newKeySet();
    private final java.util.Map<UUID, Long> lastReminder = new ConcurrentHashMap<>();

    public MainReviveCheckTask(SSoggySouls plugin) {
        this.plugin = plugin;
    }

    public void addSpectator(UUID uuid) {
        trackedSpectators.add(uuid);
    }

    public void removeSpectator(UUID uuid) {
        trackedSpectators.remove(uuid);
    }

    @Override
    public void run() {
        // Clean up tracking set: remove offline players or those who are no longer spectators/have bypass
        trackedSpectators.removeIf(uuid -> {
            Player p = Bukkit.getPlayer(uuid);
            return p == null || p.getGameMode() != GameMode.SPECTATOR || p.hasPermission(PERM_BYPASS);
        });

        if (trackedSpectators.isEmpty()) return;

        if (plugin.isDebugMode()) {
            plugin.debug("Main revive check: scanning " + trackedSpectators.size() + " spectator(s)...");
        }

        lastReminder.keySet().retainAll(trackedSpectators);

        Set<UUID> snapshot = new java.util.HashSet<>(trackedSpectators);
        sendReminders(snapshot);
        org.ssoggy.ssoggysouls.util.DbTasks.runDbLogged(plugin, "main revive check", () -> {
            java.util.Map<UUID, Boolean> deathStatuses = plugin.getDatabaseManager().arePlayersDead(snapshot);
            List<UUID> revived = new ArrayList<>();

            for (UUID uuid : snapshot) {
                Boolean isDead = deathStatuses.get(uuid);
                if (isDead != null && !isDead) {
                    revived.add(uuid);
                    if (plugin.isDebugMode()) {
                        plugin.debug("Spectator " + uuid + " is no longer dead in DB, restoring...");
                    }
                }
            }

            if (!revived.isEmpty()) {
                Bukkit.getScheduler().runTask(plugin, () -> restoreAll(revived));
            }
        });
    }

    /**
     * Periodically shows dead spectators on Main an action-bar reminder that they are
     * waiting for a revive. Shares limbo.reminder-interval-seconds with the Limbo
     * reminder; 0 disables it.
     */
    private void sendReminders(Set<UUID> snapshot) {
        int intervalSeconds = plugin.getConfig() != null
                ? plugin.getConfig().getInt("limbo.reminder-interval-seconds", 15) : 15;
        if (intervalSeconds <= 0) return;
        long intervalMs = intervalSeconds * 1000L;
        long now = System.currentTimeMillis();
        for (UUID uuid : snapshot) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null || !p.isOnline()) continue;
            Long last = lastReminder.get(uuid);
            if (last != null && now - last < intervalMs) continue;
            lastReminder.put(uuid, now);
            p.sendActionBar(net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
                    .legacyAmpersand().deserialize(MessageUtil.getRaw("limbo-reminder")));
        }
    }

    private void restoreAll(List<UUID> uuids) {
        for (UUID uuid : uuids) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null && player.isOnline()) {
                // Silent restore + revive cooldown instead of a raw setGameMode, so the
                // change isn't picked up as an external HRM revive and the player is
                // protected from instantly losing the life they were just given.
                if (plugin.getMainServerListener() != null) {
                    plugin.getMainServerListener().restoreSpectatorSilently(player);
                } else {
                    player.setGameMode(GameMode.SURVIVAL);
                }
                player.sendMessage(MessageUtil.get("revive-success"));
                org.ssoggy.ssoggysouls.util.TitleUtil.show(player, "title-revived");
                org.ssoggy.ssoggysouls.util.SoundFxUtil.playRevive(player);
                org.ssoggy.ssoggysouls.util.TabFooterUtil.refresh(plugin, player.getUniqueId());
                plugin.getLogger().log(Level.INFO,
                        "Restored {0} from spectator to survival (revived in DB).",
                        player.getName());
            }
        }
    }
}
