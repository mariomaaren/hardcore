package org.ssoggy.ssoggysouls.util;

import org.bukkit.command.CommandSender;

/**
 * Helpers for running database-backed command work off the main thread.
 * Kept separate from {@link CommandUtil} so command tests that statically mock
 * {@code CommandUtil} do not accidentally stub these out.
 */
public final class DbTasks {

    private DbTasks() {
    }

    /**
     * Runs a database-backed command task asynchronously. Unlike a bare
     * {@code runTaskAsynchronously}, an exception (e.g. the database went away mid-query)
     * is logged and reported to the sender on the main thread instead of vanishing silently.
     *
     * @param plugin the owning plugin (used for scheduling and logging)
     * @param sender the command sender to notify when the task fails
     * @param body   the task to run off the main thread
     */
    public static void runDbAsync(org.bukkit.plugin.java.JavaPlugin plugin, CommandSender sender, Runnable body) {
        // Prefer the plugin's own server (mock-friendly); fall back to the static Bukkit accessor.
        org.bukkit.Server server = plugin.getServer();
        org.bukkit.scheduler.BukkitScheduler resolved = server != null ? server.getScheduler() : null;
        final org.bukkit.scheduler.BukkitScheduler scheduler = resolved != null ? resolved : org.bukkit.Bukkit.getScheduler();
        scheduler.runTaskAsynchronously(plugin, () -> {
            try {
                body.run();
            } catch (Exception e) {
                plugin.getLogger().warning("Async command task failed: " + e);
                scheduler.runTask(plugin, () -> sender.sendMessage(MessageUtil.get("command-error-database")));
            }
        });
    }
}
