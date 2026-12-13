package org.ssoggy.ssoggysouls.command;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;

import org.ssoggy.ssoggysouls.SSoggySouls;
import org.ssoggy.ssoggysouls.database.DatabaseManager;
import org.ssoggy.ssoggysouls.model.PlayerData;
import org.ssoggy.ssoggysouls.util.CommandUtil;
import org.ssoggy.ssoggysouls.util.MessageUtil;
import org.ssoggy.ssoggysouls.util.PermissionUtil;
import org.ssoggy.ssoggysouls.util.PlayerRevivalUtil;
import org.ssoggy.ssoggysouls.util.TabCompleteUtil;
import org.ssoggy.ssoggysouls.util.AdminLogger;

public class SetLivesCommand implements CommandExecutor, TabCompleter {

    private final SSoggySouls plugin;
    private final DatabaseManager db;

    public SetLivesCommand(SSoggySouls plugin) {
        this.plugin = plugin;
        this.db = plugin.getDatabaseManager();
    }

    @Override
    @SuppressWarnings("java:S3516")
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!CommandUtil.checkPermission(sender, "ssoggysouls.admin")) {
            return true;
        }

        // Security check: Prevent Limbo-only OP from using this command
        if (PermissionUtil.isBlockedByLimboOpSecurity(sender, plugin)) {
            PermissionUtil.sendSecurityBlockMessage(sender, plugin);
            return true;
        }

        if (args.length != 2) {
            CommandUtil.sendInteractiveUsage(sender, MessageUtil.getRaw("usage-psetlives"), "/psetlives ");
            return true;
        }

        String targetName = args[0];
        int lives;

        try {
            lives = Integer.parseInt(args[1]);
        } catch (NumberFormatException e) {
            CommandUtil.sendInteractiveUsage(sender, MessageUtil.getRaw("error-invalid-number", "input", args[1]), "/" + label + " " + args[0] + " ");
            return true;
        }

        if (lives < 0) {
            CommandUtil.sendInteractiveUsage(sender, MessageUtil.getRaw("error-lives-negative"), "/psetlives " + targetName + " ");
            return true;
        }

        int maxLives = plugin.getMaxLives();
        if (maxLives > 0 && lives > maxLives) {
            CommandUtil.sendInteractiveUsage(sender, MessageUtil.getRaw("error-lives-max", "max", maxLives), "/psetlives " + targetName + " ");
            return true;
        }

        final int newLives = lives;
        org.ssoggy.ssoggysouls.util.DbTasks.runDbAsync(plugin, sender, () -> {
            PlayerData data = db.getPlayerByName(targetName);

            if (data == null) {
                send(sender, MessageUtil.get("revive-player-not-found",
                        "player", targetName));
                return;
            }

            boolean wasDead = data.isDead();
            db.setLives(data.getUuid(), newLives);
            org.ssoggy.ssoggysouls.util.TabFooterUtil.refresh(plugin, data.getUuid());

            AdminLogger.log(plugin, sender.getName(), "set " + data.getUsername() + "'s lives to " + newLives);
            send(sender, MessageUtil.get("lives-set",
                    "player", data.getUsername(),
                    "lives", newLives));

            // In-game effects must run on the main thread (scheduler, Bukkit API)
            Bukkit.getScheduler().runTask(plugin, () -> {
                org.bukkit.entity.Player target = Bukkit.getPlayer(data.getUuid());
                if (target == null || !target.isOnline()) return;

                if (wasDead && newLives > 0) {
                    // Revived: restore them and clean up any dropped heads
                    PlayerRevivalUtil.restoreOnlineSpectator(plugin, data);
                    plugin.removeDroppedHeads(data.getUuid());
                } else if (!wasDead && newLives == 0) {
                    // Killed by admin: apply the same in-game death transition as a real death
                    org.ssoggy.ssoggysouls.util.DeathTransitionUtil.applyDeathTransition(plugin, target);
                }
            });
        });

        return true;
    }

    /** This runs on an async thread; Bukkit's sendMessage must be called on the main thread. */
    private void send(CommandSender sender, String message) {
        Bukkit.getScheduler().runTask(plugin, () -> sender.sendMessage(message));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command,
                                       String alias, String[] args) {
        if (!sender.hasPermission("ssoggysouls.admin")) {
            return List.of();
        }
        if (args.length == 1) {
            return TabCompleteUtil.getOnlinePlayerNames(args[0]);
        }
        if (args.length == 2) {
            return TabCompleteUtil.filterStartsWith(Arrays.asList("1", "2", "3", "5"), args[1]);
        }
        return Collections.emptyList();
    }
}
