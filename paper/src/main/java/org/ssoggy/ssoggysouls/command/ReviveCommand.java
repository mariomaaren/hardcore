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
import org.ssoggy.ssoggysouls.util.CommandUtil;
import org.ssoggy.ssoggysouls.util.MessageUtil;
import org.ssoggy.ssoggysouls.util.PermissionUtil;
import org.ssoggy.ssoggysouls.util.PlayerRevivalUtil;
import org.ssoggy.ssoggysouls.util.TabCompleteUtil;
import org.ssoggy.ssoggysouls.util.AdminLogger;

public class ReviveCommand implements CommandExecutor, TabCompleter {

    private static final String KEY_PLAYER = "player";

    private final SSoggySouls plugin;
    private final DatabaseManager db;

    public ReviveCommand(SSoggySouls plugin) {
        this.plugin = plugin;
        this.db = plugin.getDatabaseManager();
    }

    @Override
    @SuppressWarnings("java:S3516")
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!CommandUtil.checkPermission(sender, "ssoggysouls.revive")) {
            return true;
        }

        // Security check: Prevent Limbo-only OP from using this command
        if (PermissionUtil.isBlockedByLimboOpSecurity(sender, plugin)) {
            PermissionUtil.sendSecurityBlockMessage(sender, plugin);
            return true;
        }

        if (args.length != 1) {
            CommandUtil.sendInteractiveUsage(sender, MessageUtil.getRaw("usage-revive"), "/revive ");
            return true;
        }

        String targetName = args[0];

        org.ssoggy.ssoggysouls.util.DbTasks.runDbAsync(plugin, sender, () -> {
            PlayerData data = db.getPlayerByName(targetName);

            if (data == null) {
                send(sender, MessageUtil.get("revive-player-not-found",
                        KEY_PLAYER, targetName));
                return;
            }

            if (!data.isDead()) {
                send(sender, MessageUtil.get("revive-not-dead",
                        KEY_PLAYER, data.getUsername()));
                return;
            }

            int livesToRestore = plugin.getLivesOnRevive();
            boolean success = db.revivePlayer(data.getUuid(), livesToRestore);

            if (success) {
                AdminLogger.log(plugin, sender.getName(), "revived " + data.getUsername() + " (lives: " + livesToRestore + ")");
                org.ssoggy.ssoggysouls.util.TabFooterUtil.refresh(plugin, data.getUuid());
                send(sender, MessageUtil.get("revive-admin-success",
                        KEY_PLAYER, data.getUsername(),
                        "lives", livesToRestore));
                // In-game work (scheduler, world scans, Bukkit API) must run on the main thread
                Bukkit.getScheduler().runTask(plugin, () -> {
                    restoreOnlineSpectator(data);

                    // Remove any dropped player head items from all worlds
                    plugin.removeDroppedHeads(data.getUuid());
                });
            } else {
                send(sender, MessageUtil.get("command-error-database"));
            }
        });

        return true;
    }

    /** This runs on an async thread; Bukkit's sendMessage must be called on the main thread. */
    private void send(CommandSender sender, String message) {
        Bukkit.getScheduler().runTask(plugin, () -> sender.sendMessage(message));
    }

    private void restoreOnlineSpectator(PlayerData data) {
        PlayerRevivalUtil.restoreOnlineSpectator(plugin, data);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command,
                                       String alias, String[] args) {
        if (!sender.hasPermission("ssoggysouls.revive")) {
            return List.of();
        }
        if (args.length == 1) {
            // Dead players are usually in spectator mode — suggest them first so the
            // most likely revive targets show up at the top of the tab list.
            List<String> dead = new java.util.ArrayList<>();
            List<String> others = new java.util.ArrayList<>();
            String prefix = args[0] == null ? "" : args[0];
            for (org.bukkit.entity.Player p : Bukkit.getOnlinePlayers()) {
                String name = p.getName();
                if (name == null || !name.regionMatches(true, 0, prefix, 0, prefix.length())) continue;
                if (p.getGameMode() == org.bukkit.GameMode.SPECTATOR) {
                    dead.add(name);
                } else {
                    others.add(name);
                }
            }
            dead.sort(String.CASE_INSENSITIVE_ORDER);
            others.sort(String.CASE_INSENSITIVE_ORDER);
            dead.addAll(others);
            return dead;
        }
        return Collections.emptyList();
    }
}
