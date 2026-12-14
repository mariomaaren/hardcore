package org.ssoggy.ssoggysouls.task;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import org.ssoggy.ssoggysouls.SSoggySouls;
import org.ssoggy.ssoggysouls.util.MessageUtil;
import org.ssoggy.ssoggysouls.util.ServerTransferUtil;

import java.util.concurrent.ConcurrentHashMap;

public class LimboCheckTask extends BukkitRunnable {

    private final SSoggySouls plugin;
    private final Set<UUID> trackedPlayers = ConcurrentHashMap.newKeySet();

    // Last action-bar reminder per dead player, so the Limbo wait doesn't feel like a soft-lock
    private final java.util.Map<UUID, Long> lastReminder = new ConcurrentHashMap<>();

    public LimboCheckTask(SSoggySouls plugin) {
        this.plugin = plugin;
    }

    public void addPlayer(UUID uuid) {
        trackedPlayers.add(uuid);
    }

    public void removePlayer(UUID uuid) {
        trackedPlayers.remove(uuid);
        lastReminder.remove(uuid);
    }

    @Override
    public void run() {
        // Clean up offline players or those already back in survival
        trackedPlayers.removeIf(uuid -> {
            Player p = Bukkit.getPlayer(uuid);
            boolean gone = p == null || p.getGameMode() == org.bukkit.GameMode.SURVIVAL;
            if (gone) lastReminder.remove(uuid);
            return gone;
        });

        if (trackedPlayers.isEmpty()) return;

        sendReminders();

        // Avoid string concatenation overhead unless debug is enabled
        if (plugin.isDebugMode()) {
            plugin.debug("Limbo check: scanning " + trackedPlayers.size() + " player(s)...");
        }

        Set<UUID> snapshot = new java.util.HashSet<>(trackedPlayers);
        org.ssoggy.ssoggysouls.util.DbTasks.runDbLogged(plugin, "limbo revive check", () -> {
            List<UUID> toRelease = findRevivedPlayers(snapshot);
            if (!toRelease.isEmpty()) {
                Bukkit.getScheduler().runTask(plugin, () -> releaseAll(toRelease));
            }
        });
    }

    /** Periodically shows dead players an action-bar reminder that they're waiting for a revive. */
    private void sendReminders() {
        // Read live so /psadmin reload picks up limbo.reminder-interval-seconds; 0 disables
        int intervalSeconds = plugin.getConfig() != null
                ? plugin.getConfig().getInt("limbo.reminder-interval-seconds", 15) : 15;
        if (intervalSeconds <= 0) return;
        long intervalMs = intervalSeconds * 1000L;
        long now = System.currentTimeMillis();
        for (UUID uuid : trackedPlayers) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null || !p.isOnline()) continue;
            Long last = lastReminder.get(uuid);
            if (last != null && now - last < intervalMs) continue;
            lastReminder.put(uuid, now);
            p.sendActionBar(net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
                    .legacyAmpersand().deserialize(MessageUtil.getRaw("limbo-reminder")));
        }
    }

    private List<UUID> findRevivedPlayers(Set<UUID> onlinePlayers) {
        List<UUID> toRelease = new ArrayList<>();
        java.util.Map<UUID, Boolean> deathStatuses = plugin.getDatabaseManager().arePlayersDead(onlinePlayers);
        for (UUID uuid : onlinePlayers) {
            if (Boolean.FALSE.equals(deathStatuses.get(uuid))) {
                toRelease.add(uuid);
                // Avoid string concatenation overhead unless debug is enabled
                if (plugin.isDebugMode()) {
                    plugin.debug("Player " + uuid + " has been revived! Releasing...");
                }
            }
        }
        return toRelease;
    }

    private void releaseAll(List<UUID> uuids) {
        for (UUID uuid : uuids) {
            trackedPlayers.remove(uuid);
            lastReminder.remove(uuid);
            Player player = Bukkit.getPlayer(uuid);
            if (player != null && player.isOnline()) {
                releasePlayer(player);
            }
        }
    }

    private void releasePlayer(Player player) {
        plugin.getLogger().log(Level.INFO, "Releasing {0} from Limbo!", player.getName());

        player.setGameMode(org.bukkit.GameMode.SURVIVAL);
        player.sendMessage(MessageUtil.get("revive-success"));
        org.ssoggy.ssoggysouls.util.TitleUtil.show(player, "title-revived");
        org.ssoggy.ssoggysouls.util.SoundFxUtil.playRevive(player);
        org.ssoggy.ssoggysouls.util.TabFooterUtil.refresh(plugin, player.getUniqueId());

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                ServerTransferUtil.sendToMain(player);
            }
        }, 40L);
    }
}
