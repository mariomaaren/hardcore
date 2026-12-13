package org.ssoggy.ssoggysouls.util;

import org.ssoggy.ssoggysouls.SSoggySouls;
import java.util.logging.Level;

public class AdminLogger {

    public static final String LOG_FILE_NAME = AdminLog.LOG_FILE_NAME;

    private AdminLogger() {
    }

    public static void log(SSoggySouls plugin, String sender, String action) {
        String safeSender = AdminLog.sanitize(sender);
        String safeAction = AdminLog.sanitize(action);
        plugin.getLogger().log(Level.INFO, "[Admin Log] {0}: {1}", new Object[] { safeSender, safeAction });

        // File I/O must not run on the main thread (callers are commands/events there)
        org.bukkit.Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> writeEntry(plugin, safeSender, safeAction));
    }

    private static void writeEntry(SSoggySouls plugin, String safeSender, String safeAction) {
        AdminLog.writeEntry(plugin.getDataFolder(), AdminLog.formatEntry(safeSender, safeAction),
                e -> plugin.getLogger().log(Level.SEVERE, "Failed to write to admin log file", e));
    }
}
