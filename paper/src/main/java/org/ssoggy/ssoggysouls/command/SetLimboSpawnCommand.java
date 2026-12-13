package org.ssoggy.ssoggysouls.command;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import org.ssoggy.ssoggysouls.SSoggySouls;
import org.ssoggy.ssoggysouls.util.CommandUtil;
import org.ssoggy.ssoggysouls.util.MessageUtil;
import org.ssoggy.ssoggysouls.util.PermissionUtil;
import org.ssoggy.ssoggysouls.util.AdminLogger;

public class SetLimboSpawnCommand implements CommandExecutor {

    private final SSoggySouls plugin;

    public SetLimboSpawnCommand(SSoggySouls plugin) {
        this.plugin = plugin;
    }

    @Override
    @SuppressWarnings("java:S3516")
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (sender == null) {
            return false;
        }
        if (!CommandUtil.checkPermission(sender, "ssoggysouls.admin")) {
            return true;
        }

        if (PermissionUtil.isBlockedByLimboOpSecurity(sender, plugin)) {
            PermissionUtil.sendSecurityBlockMessage(sender, plugin);
            return true;
        }

        if (!(sender instanceof Player player)) {
            sender.sendMessage(MessageUtil.get("command-only-players"));
            return false;
        }

        // The Limbo spawn is only meaningful on the Limbo server; running this on
        // Main would write Main's world name into limbo.spawn
        if (!plugin.isLimboServer()) {
            player.sendMessage(MessageUtil.get("not-limbo-server"));
            return true;
        }

        Location loc = player.getLocation();
        if (loc == null) {
            return false;
        }

        plugin.saveLimboSpawn(loc);
        player.sendMessage(MessageUtil.get("limbo-spawn-set"));

        World world = loc.getWorld();
        String worldName = world != null ? world.getName() : "unknown";

        org.bukkit.Bukkit.getScheduler().runTaskAsynchronously(plugin, () ->
            AdminLogger.log(plugin, player.getName(), "set the limbo spawn to " + String.format(java.util.Locale.ROOT, "%.1f, %.1f, %.1f", loc.getX(), loc.getY(), loc.getZ()) + " in " + worldName)
        );

        return true;
    }
}