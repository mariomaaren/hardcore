package org.ssoggy.ssoggysouls.command.action;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class AdminLogActionTest {

    @TempDir
    File tempDir;

    @Test
    void testExecute_FileNotFound() {
        File file = new File(tempDir, "doesnotexist.log");
        AdminLogAction.AdminLogResult result = AdminLogAction.execute(file, 15);

        assertEquals(AdminLogAction.ResultType.FILE_NOT_FOUND, result.type);
        assertNull(result.lines);
    }

    @Test
    void testExecute_EmptyFile() throws IOException {
        File file = new File(tempDir, "empty.log");
        file.createNewFile();

        AdminLogAction.AdminLogResult result = AdminLogAction.execute(file, 15);

        assertEquals(AdminLogAction.ResultType.SUCCESS, result.type);
        assertNotNull(result.lines);
        assertEquals(0, result.lines.size());
    }

    @Test
    void testExecute_Success() throws IOException {
        File file = new File(tempDir, "success.log");
        Files.write(file.toPath(), List.of("line 1", "line 2"));

        AdminLogAction.AdminLogResult result = AdminLogAction.execute(file, 15);

        assertEquals(AdminLogAction.ResultType.SUCCESS, result.type);
        assertNotNull(result.lines);
        assertEquals(2, result.lines.size());
    }

    @Test
    void testExecute_FallsBackToRotatedBackup() throws IOException {
        File file = new File(tempDir, "admin.log");
        Files.write(file.toPath(), List.of("new-1", "new-2"));
        File backup = new File(tempDir, "admin.log.1");
        Files.write(backup.toPath(), List.of("old-1", "old-2", "old-3"));

        AdminLogAction.AdminLogResult result = AdminLogAction.execute(file, 4);

        assertEquals(AdminLogAction.ResultType.SUCCESS, result.type);
        assertEquals(List.of("old-2", "old-3", "new-1", "new-2"), List.copyOf(result.lines));
    }

    @Test
    void testExecute_BackupOnlyPartiallyUsed() throws IOException {
        File file = new File(tempDir, "admin.log");
        Files.write(file.toPath(), List.of("new-1"));
        File backup = new File(tempDir, "admin.log.1");
        Files.write(backup.toPath(), List.of("old-1", "old-2", "old-3"));

        AdminLogAction.AdminLogResult result = AdminLogAction.execute(file, 3);

        assertEquals(AdminLogAction.ResultType.SUCCESS, result.type);
        assertEquals(List.of("old-2", "old-3", "new-1"), List.copyOf(result.lines));
    }

    @Test
    void testExecute_ReadError() throws IOException {
        File file = new File(tempDir, "error.log");
        file.createNewFile();
        // Making it an invalid path or directory to force IOException in Files.lines
        File dir = new File(tempDir, "dir");
        dir.mkdir();

        AdminLogAction.AdminLogResult result = AdminLogAction.execute(dir, 15);
        assertEquals(AdminLogAction.ResultType.READ_ERROR, result.type);
        assertNull(result.lines);
    }
}
