package org.ssoggy.ssoggysouls.command;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import org.ssoggy.ssoggysouls.SSoggySouls;
import org.ssoggy.ssoggysouls.util.MessageUtil;
import org.ssoggy.ssoggysouls.util.ServerTransferUtil;

public class VisitLimboCommand implements CommandExecutor {

    private final SSoggySouls plugin;

    public VisitLimboCommand(SSoggySouls plugin) {
        this.plugin = plugin;
    }

    @Override
    @SuppressWarnings("java:S3516")
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (sender != null && !org.ssoggy.ssoggysouls.util.CommandUtil.checkPermission(sender, "ssoggysouls.visit")) {
            return true;
        }
        if (sender instanceof Player player) {
            handleVisit(sender, player);
        } else if (sender != null) {
            sender.sendMessage(MessageUtil.get("command-only-players"));
        }
        return true;
    }

    private void handleVisit(CommandSender sender, Player player) {
        // Single-server (SQLite) setups have no Limbo server to travel to
        if (plugin.isSingleServerMode()) {
            player.sendMessage(MessageUtil.get("limbo-visit-single-server"));
            return;
        }
        // Already on Limbo: nothing to travel to (matches the loaders)
        if (plugin.isLimboServer()) {
            player.sendMessage(MessageUtil.get("limbo-not-in-limbo"));
            return;
        }
        org.ssoggy.ssoggysouls.util.DbTasks.runDbAsync(plugin, sender, () -> {
            boolean isDead = plugin.getDatabaseManager().isPlayerDead(player.getUniqueId());

            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) return;

                if (isDead) {
                    player.sendMessage(MessageUtil.get("limbo-visit-already-dead"));
                } else {
                    player.sendMessage(MessageUtil.get("limbo-visit-going"));
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (player.isOnline()) {
                            ServerTransferUtil.sendToLimbo(player);
                        }
                    }, 20L);
                }
            });
        });
    }
}
