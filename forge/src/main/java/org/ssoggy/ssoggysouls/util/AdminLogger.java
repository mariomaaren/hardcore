package org.ssoggy.ssoggysouls.util;

import net.minecraftforge.fml.loading.FMLPaths;
import org.ssoggy.ssoggysouls.SSoggySoulsMod;

import java.io.File;

public class AdminLogger {

    public static final String LOG_FILE_NAME = AdminLog.LOG_FILE_NAME;

    private AdminLogger() {
    }

    public static void log(String sender, String action) {
        String safeSender = AdminLog.sanitize(sender);
        String safeAction = AdminLog.sanitize(action);
        File dataFolder = FMLPaths.CONFIGDIR.get().resolve(SSoggySoulsMod.MODID).toFile();
        AdminLog.writeEntry(dataFolder, AdminLog.formatEntry(safeSender, safeAction),
                e -> SSoggySoulsMod.LOGGER.error("Failed to write to admin log file", e));
        SSoggySoulsMod.LOGGER.info("[Admin Log] {}: {}", safeSender, safeAction);
    }
}
