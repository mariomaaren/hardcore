package org.ssoggy.ssoggysouls.util;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.function.Consumer;

/**
 * Shared admin-log file handling for all platforms: sanitizing, entry formatting,
 * and size-capped writing with a single {@code .1} backup. Each platform's AdminLogger
 * keeps its own console logging and delegates the file work here.
 */
public final class AdminLog {

    public static final String LOG_FILE_NAME = "admin.log";

    /** Rotate once the log grows past this size, keeping a single .1 backup. */
    public static final long DEFAULT_MAX_LOG_BYTES = 5L * 1024 * 1024;

    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final Object WRITE_LOCK = new Object();

    private AdminLog() {
    }

    /** Strips line breaks so a crafted name/action can't forge extra log lines. */
    public static String sanitize(String input) {
        if (input == null) return "null";
        return input.replace('\n', '_').replace('\r', '_');
    }

    /** Builds the {@code [timestamp] ADMIN ACTION - sender: action} line. Inputs must be pre-sanitized. */
    public static String formatEntry(String safeSender, String safeAction) {
        String timestamp = DATE_FORMAT.format(LocalDateTime.now());
        return String.format("[%s] ADMIN ACTION - %s: %s", timestamp, safeSender, safeAction);
    }

    /** Writes one entry, rotating to {@code admin.log.1} first when the log exceeds the default cap. */
    public static void writeEntry(File dataFolder, String entry, Consumer<Exception> onError) {
        writeEntry(dataFolder, entry, DEFAULT_MAX_LOG_BYTES, onError);
    }

    /** Visible for testing: same as {@link #writeEntry(File, String, Consumer)} with a custom size cap. */
    static void writeEntry(File dataFolder, String entry, long maxLogBytes, Consumer<Exception> onError) {
        if (!dataFolder.exists()) {
            dataFolder.mkdirs();
        }
        File logFile = new File(dataFolder, LOG_FILE_NAME);
        synchronized (WRITE_LOCK) {
            try {
                if (logFile.exists() && logFile.length() > maxLogBytes) {
                    File backup = new File(dataFolder, LOG_FILE_NAME + ".1");
                    java.nio.file.Files.deleteIfExists(backup.toPath());
                    java.nio.file.Files.move(logFile.toPath(), backup.toPath());
                }
                try (FileWriter fw = new FileWriter(logFile, StandardCharsets.UTF_8, true);
                        PrintWriter pw = new PrintWriter(fw)) {
                    pw.println(entry);
                }
            } catch (IOException e) {
                if (onError != null) {
                    onError.accept(e);
                }
            }
        }
    }
}
