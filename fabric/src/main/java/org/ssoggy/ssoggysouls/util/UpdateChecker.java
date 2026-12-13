package org.ssoggy.ssoggysouls.util;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import org.ssoggy.ssoggysouls.SSoggySoulsMod;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

public class UpdateChecker {
    private static final String GITHUB_API = "https://api.github.com/repos/SSoggyTacoMan/SSoggySouls-for-Hardcore/releases/latest";
    private static final String DOWNLOAD_PAGE = "https://modrinth.com/project/Pb03qu6T";
    private static final String BORDER_EMPTY = "║                                                             ║";
    private static final String BORDER_TOP = "╔═════════════════════════════════════════════════════════════╗";
    private static final String BORDER_BOTTOM = "╚═════════════════════════════════════════════════════════════╝";

    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    private static String currentVersion;
    // Set when a newer release exists; read by the in-game join notification
    private static volatile String pendingUpdateVersion;

    public UpdateChecker() {
        this.currentVersion = FabricLoader.getInstance()
                .getModContainer(SSoggySoulsMod.MOD_ID)
                .map(mod -> mod.getMetadata().getVersion().getFriendlyString())
                .orElse("0.0.0");
    }

    public void checkForUpdates() {
        // Bolt Optimization: Replace synchronous HttpURLConnection within CompletableFuture.runAsync()
        // with the non-blocking java.net.http.HttpClient.sendAsync() to prevent thread starvation
        // in the ForkJoinPool.commonPool().
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(GITHUB_API))
                .timeout(Duration.ofSeconds(5))
                .header("User-Agent", "SSoggySouls-UpdateChecker")
                .GET()
                .build();

        HTTP_CLIENT.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .whenComplete((response, throwable) -> {
                    if (throwable != null) {
                        SSoggySoulsMod.LOGGER.warn("Failed to check for updates", throwable);
                        return;
                    }

                    int responseCode = response.statusCode();
                    if (responseCode != 200) {
                        SSoggySoulsMod.LOGGER.warn("Failed to check for updates. HTTP response code: {}", responseCode);
                        return;
                    }

                    try {
                        JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
                        if (!json.has("tag_name")) {
                            SSoggySoulsMod.LOGGER.warn("Update response missing 'tag_name'");
                            return;
                        }
                        String latestVersion = json.get("tag_name").getAsString();

                        if (latestVersion.startsWith("v")) {
                            latestVersion = latestVersion.substring(1);
                        }

                        if (isNewerVersion(latestVersion, currentVersion)) {
                            showUpdateNotification(latestVersion);
                        } else {
                            SSoggySoulsMod.LOGGER.info("You are running the latest version!");
                        }
                    } catch (Exception e) {
                        SSoggySoulsMod.LOGGER.warn("Failed to parse update response", e);
                    }
                });
    }

    private boolean isNewerVersion(String latest, String current) {
        String[] latestParts = latest.split("\\.");
        String[] currentParts = current.split("\\.");

        int maxLength = Math.max(latestParts.length, currentParts.length);

        for (int i = 0; i < maxLength; i++) {
            int latestPart = i < latestParts.length ? parseVersionPart(latestParts[i]) : 0;
            int currentPart = i < currentParts.length ? parseVersionPart(currentParts[i]) : 0;

            if (latestPart > currentPart) {
                return true;
            } else if (latestPart < currentPart) {
                return false;
            }
        }

        return false;
    }

    private int parseVersionPart(String part) {
        try {
            return Integer.parseInt(part.replaceAll("\\D", ""));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**  the newer version found on the last check, or null if up to date */
    public static String getPendingUpdateVersion() {
        return pendingUpdateVersion;
    }

    /**
     * In-game update notice for OPs (the console banner is easy to miss on a busy server).
     */
    public static void notifyPlayerIfUpdateAvailable(net.minecraft.server.level.ServerPlayer player) {
        String latest = pendingUpdateVersion;
        if (latest == null || !player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER)) return;
        player.sendSystemMessage(MessageUtil.get("update-available", "version", latest, "current", currentVersion));
        player.sendSystemMessage(MessageUtil.getNoPrefix("update-download")
                .copy()
                .withStyle(style -> style
                        .withClickEvent(new net.minecraft.network.chat.ClickEvent.OpenUrl(java.net.URI.create("https://modrinth.com/project/Pb03qu6T")))
                        .withHoverEvent(new net.minecraft.network.chat.HoverEvent.ShowText(MessageUtil.getNoPrefix("update-download-hint")))));
    }

    private void showUpdateNotification(String latestVersion) {
        pendingUpdateVersion = latestVersion;
        if (SSoggySoulsMod.LOGGER.isInfoEnabled()) {
            SSoggySoulsMod.LOGGER.info("");
            SSoggySoulsMod.LOGGER.info(BORDER_TOP);
            SSoggySoulsMod.LOGGER.info(BORDER_EMPTY);
            SSoggySoulsMod.LOGGER.info("║                    ~ UPDATE AVAILABLE ~                     ║");
            SSoggySoulsMod.LOGGER.info(BORDER_EMPTY);
            SSoggySoulsMod.LOGGER.info("║   Current version: {}║", String.format("%-41s", currentVersion));
            SSoggySoulsMod.LOGGER.info("║   Latest version:  {}║", String.format("%-41s", latestVersion));
            SSoggySoulsMod.LOGGER.info(BORDER_EMPTY);
            SSoggySoulsMod.LOGGER.info("║   Download: {}║", String.format("%-48s", DOWNLOAD_PAGE));
            SSoggySoulsMod.LOGGER.info(BORDER_EMPTY);
            SSoggySoulsMod.LOGGER.info(BORDER_BOTTOM);
            SSoggySoulsMod.LOGGER.info("");
        }
    }
}
