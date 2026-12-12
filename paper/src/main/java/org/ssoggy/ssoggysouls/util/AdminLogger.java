package org.ssoggy.ssoggysouls.util;

import org.ssoggy.ssoggysouls.SSoggySouls;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.logging.Level;

public class AdminLogger {

    public static final String LOG_FILE_NAME = "admin.log";
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final Object WRITE_LOCK = new Object();

    private AdminLogger() {
    }

    private static String sanitize(String input) {
        if (input == null) return "null";
        return input.replace('\n', '_').replace('\r', '_');
    }

    // Rotate once the log grows past this size, keeping a single .1 backup
    private static final long MAX_LOG_BYTES = 5L * 1024 * 1024;

    public static void log(SSoggySouls plugin, String sender, String action) {
        String safeSender = sanitize(sender);
        String safeAction = sanitize(action);
        plugin.getLogger().log(Level.INFO, "[Admin Log] {0}: {1}", new Object[] { safeSender, safeAction });

        // File I/O must not run on the main thread (callers are commands/events there)
        org.bukkit.Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> writeEntry(plugin, safeSender, safeAction));
    }

    private static void writeEntry(SSoggySouls plugin, String safeSender, String safeAction) {
        File dataFolder = plugin.getDataFolder();
        if (!dataFolder.exists()) {
            dataFolder.mkdirs();
        }

        File logFile = new File(dataFolder, LOG_FILE_NAME);
        synchronized (WRITE_LOCK) {
            try {
                if (logFile.exists() && logFile.length() > MAX_LOG_BYTES) {
                    File backup = new File(dataFolder, LOG_FILE_NAME + ".1");
                    java.nio.file.Files.deleteIfExists(backup.toPath());
                    java.nio.file.Files.move(logFile.toPath(), backup.toPath());
                }
                try (FileWriter fw = new FileWriter(logFile, java.nio.charset.StandardCharsets.UTF_8, true);
                        PrintWriter pw = new PrintWriter(fw)) {
                    String timestamp = DATE_FORMAT.format(LocalDateTime.now());
                    pw.println(String.format("[%s] ADMIN ACTION - %s: %s", timestamp, safeSender, safeAction));
                }
            } catch (IOException e) {
                plugin.getLogger().log(Level.SEVERE, "Failed to write to admin log file", e);
            }
        }
    }
}
