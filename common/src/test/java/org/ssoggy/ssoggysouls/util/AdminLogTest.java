package org.ssoggy.ssoggysouls.util;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AdminLogTest {

    @TempDir
    Path tempDir;

    @Test
    void testSanitize() {
        assertEquals("null", AdminLog.sanitize(null));
        assertEquals("a_b_c", AdminLog.sanitize("a\nb\rc"));
        assertEquals("plain", AdminLog.sanitize("plain"));
    }

    @Test
    void testFormatEntry() {
        String entry = AdminLog.formatEntry("Admin", "did thing");
        assertTrue(entry.endsWith("ADMIN ACTION - Admin: did thing"), entry);
        assertTrue(entry.startsWith("["), entry);
    }

    @Test
    void testWriteEntryCreatesFolderAndAppends() throws IOException {
        File dataFolder = tempDir.resolve("nested").toFile();
        AdminLog.writeEntry(dataFolder, "line1", e -> { throw new RuntimeException(e); });
        AdminLog.writeEntry(dataFolder, "line2", e -> { throw new RuntimeException(e); });

        List<String> lines = Files.readAllLines(new File(dataFolder, AdminLog.LOG_FILE_NAME).toPath());
        assertEquals(List.of("line1", "line2"), lines);
    }

    @Test
    void testWriteEntryRotatesPastCap() throws IOException {
        File dataFolder = tempDir.toFile();
        String big = "x".repeat(200);
        AdminLog.writeEntry(dataFolder, big, 100, e -> { throw new RuntimeException(e); });
        AdminLog.writeEntry(dataFolder, "after-rotation", 100, e -> { throw new RuntimeException(e); });

        File logFile = new File(dataFolder, AdminLog.LOG_FILE_NAME);
        File backup = new File(dataFolder, AdminLog.LOG_FILE_NAME + ".1");
        assertTrue(backup.exists(), "rotation should keep a .1 backup");
        assertEquals(List.of(big), Files.readAllLines(backup.toPath()));
        assertEquals(List.of("after-rotation"), Files.readAllLines(logFile.toPath()));
    }

    @Test
    void testWriteEntryReportsIoError() {
        // Make admin.log a directory so the append write fails
        File dataFolder = tempDir.toFile();
        assertTrue(new File(dataFolder, AdminLog.LOG_FILE_NAME).mkdir());

        List<Exception> errors = new ArrayList<>();
        AdminLog.writeEntry(dataFolder, "line", errors::add);
        assertEquals(1, errors.size());
    }

    @Test
    void testWriteEntryUnderCapDoesNotRotate() throws IOException {
        File dataFolder = tempDir.toFile();
        AdminLog.writeEntry(dataFolder, "short", 100, e -> { throw new RuntimeException(e); });
        assertFalse(new File(dataFolder, AdminLog.LOG_FILE_NAME + ".1").exists());
        assertEquals(List.of("short"), Files.readAllLines(new File(dataFolder, AdminLog.LOG_FILE_NAME).toPath()));
    }
}
