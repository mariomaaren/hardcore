package org.ssoggy.ssoggysouls.command;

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
import org.ssoggy.ssoggysouls.util.MessageUtil;
import org.ssoggy.ssoggysouls.util.CommandUtil;
import org.ssoggy.ssoggysouls.util.TabCompleteUtil;

public class StatusCommand implements CommandExecutor, TabCompleter {

    private static final String KEY_PLAYER = "player";

    private final SSoggySouls plugin;
    private final DatabaseManager db;

    public StatusCommand(SSoggySouls plugin) {
        this.plugin = plugin;
        this.db = plugin.getDatabaseManager();
    }

    @Override
    @SuppressWarnings({"java:S2259", "java:S3516"}) // colorize() never returns null; always returns true by design
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (sender == null) {
            return false;
        }
        if (!org.ssoggy.ssoggysouls.util.CommandUtil.checkPermission(sender, "ssoggysouls.status")) {
            return true;
        }
        String targetName;

        if (args.length >= 1) {
            targetName = args[0];
        } else if (sender instanceof org.bukkit.entity.Player player) {
            targetName = player.getName();
        } else {
            CommandUtil.sendInteractiveUsage(sender, MessageUtil.getRaw("usage-pstatus"), "/pstatus ");
            return true;
        }

        final String name = targetName;
        // Self-queries get first-person wording, matching the loader implementations
        final boolean self = sender instanceof org.bukkit.entity.Player p
                && p.getName().equalsIgnoreCase(name);

        org.ssoggy.ssoggysouls.util.DbTasks.runDbAsync(plugin, sender, () -> {
            PlayerData data = db.getPlayerByName(name);

            final String message;
            if (data == null) {
                message = MessageUtil.get("revive-player-not-found", KEY_PLAYER, name);
            } else {
                String deathTime = data.getLastDeath() > 0
                        ? new java.text.SimpleDateFormat("MMM d, HH:mm").format(new java.util.Date(data.getLastDeath()))
                        : MessageUtil.getRaw("admin-info-never");
                String graceRemaining = data.getGraceTimeRemaining(plugin.getGracePeriodMillis());
                if (data.isDead()) {
                    message = self
                            ? MessageUtil.get("status-self-dead", "time", deathTime, "deaths", data.getDeaths())
                            : MessageUtil.get("status-other-dead", KEY_PLAYER, data.getUsername(), "time", deathTime, "deaths", data.getDeaths());
                } else if (data.isInGracePeriod(plugin.getGracePeriodMillis())) {
                    message = self
                            ? MessageUtil.get("status-self-grace", "lives", data.getLives(), "time_remaining", graceRemaining, "deaths", data.getDeaths())
                            : MessageUtil.get("status-other-grace", KEY_PLAYER, data.getUsername(),
                                    "lives", data.getLives(), "time_remaining", graceRemaining, "deaths", data.getDeaths());
                } else {
                    message = self
                            ? MessageUtil.get("status-self", "lives", data.getLives(), "deaths", data.getDeaths())
                            : MessageUtil.get("status-other-alive", KEY_PLAYER, data.getUsername(), "lives", data.getLives(), "deaths", data.getDeaths());
                }
            }
            // sendMessage must run on the main thread
            Bukkit.getScheduler().runTask(plugin, () -> {
                sender.sendMessage(message);
                // Self status also shows any active post-revive protection
                if (self && data != null && !data.isDead() && !data.isInGracePeriod(plugin.getGracePeriodMillis())) {
                    long cooldownLeft = plugin.getMainServerListener() != null
                            ? plugin.getMainServerListener().getReviveCooldownRemainingSeconds(data.getUuid()) : 0L;
                    if (cooldownLeft > 0) {
                        sender.sendMessage(MessageUtil.get("status-self-cooldown",
                                "time", org.ssoggy.ssoggysouls.util.TimeUtil.formatTime(cooldownLeft * 1000L)));
                    }
                }
            });
        });

        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command,
                                       String alias, String[] args) {
        if (args.length == 1) {
            return TabCompleteUtil.getOnlinePlayerNames(args[0]);
        }
        return Collections.emptyList();
    }
}