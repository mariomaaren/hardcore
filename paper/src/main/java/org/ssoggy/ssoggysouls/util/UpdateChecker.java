package org.ssoggy.ssoggysouls.util;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.logging.Level;

import org.bukkit.plugin.Plugin;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

// i know the ascii art is crack and overlaps but i really dont care its the thought that counts am i right
public class UpdateChecker {
    private static final String GITHUB_API = "https://api.github.com/repos/SSoggyTacoMan/SSoggySouls-for-Hardcore/releases/latest";
    private static final String DOWNLOAD_PAGE = "https://modrinth.com/project/Pb03qu6T";
    private static final String BORDER_EMPTY = "║                                                             ║";
    private static final String BORDER_TOP = "╔═════════════════════════════════════════════════════════════╗";
    private static final String BORDER_BOTTOM = "╚═════════════════════════════════════════════════════════════╝";

    private static final HttpClient DEFAULT_HTTP_CLIENT = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    private final Plugin plugin;
    private final String currentVersion;
    private final HttpClient httpClient;
    // Set when a newer release exists; read by the in-game join notification
    private volatile String pendingUpdateVersion;

    public UpdateChecker(Plugin plugin) {
        this(plugin, DEFAULT_HTTP_CLIENT);
    }

    UpdateChecker(Plugin plugin, HttpClient httpClient) {
        this.plugin = plugin;
        this.currentVersion = plugin.getPluginMeta().getVersion();
        this.httpClient = httpClient;
    }

    public void checkForUpdates() {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(GITHUB_API))
                .timeout(Duration.ofSeconds(5))
                .header("User-Agent", "SSoggySouls-UpdateChecker")
                .GET()
                .build();

        httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .whenComplete((response, throwable) -> {
                    if (throwable != null) {
                        plugin.getLogger().log(Level.WARNING, "Failed to check for updates", throwable);
                        return;
                    }

                    int responseCode = response.statusCode();
                    if (responseCode != 200) {
                        plugin.getLogger().log(Level.WARNING, "Failed to check for updates. HTTP response code: {0}",
                                responseCode);
                        return;
                    }

                    try {
                        JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
                        String latestVersion = json.get("tag_name").getAsString();

                        if (latestVersion.startsWith("v")) {
                            latestVersion = latestVersion.substring(1);
                        }

                        if (isNewerVersion(latestVersion, currentVersion)) {
                            showUpdateNotification(latestVersion);
                        } else {
                            plugin.getLogger().info("You are running the latest version!");
                        }
                    } catch (Exception e) {
                        plugin.getLogger().log(Level.WARNING, "Failed to parse update response", e);
                    }
                });
    }

    boolean isNewerVersion(String latest, String current) {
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

    int parseVersionPart(String part) {
        try {
            return Integer.parseInt(part.replaceAll("\\D", ""));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** @return the newer version found on the last check, or null if up to date / check failed */
    public String getPendingUpdateVersion() {
        return pendingUpdateVersion;
    }

    private void showUpdateNotification(String latestVersion) {
        pendingUpdateVersion = latestVersion;
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            plugin.getLogger().info("");
            plugin.getLogger().info(BORDER_TOP);
            plugin.getLogger().info(BORDER_EMPTY);
            plugin.getLogger().info("║              ⚡ UPDATE AVAILABLE ⚡                           ║");
            plugin.getLogger().info(BORDER_EMPTY);
            plugin.getLogger().log(Level.INFO, "║   Current version: {0}║", String.format("%-41s", currentVersion));
            plugin.getLogger().log(Level.INFO, "║   Latest version:  {0}║", String.format("%-41s", latestVersion));
            plugin.getLogger().info(BORDER_EMPTY);
            plugin.getLogger().log(Level.INFO, "║   Download: {0}║", String.format("%-48s", DOWNLOAD_PAGE));
            plugin.getLogger().info(BORDER_EMPTY);
            plugin.getLogger().info(BORDER_BOTTOM);
            plugin.getLogger().info("");
        });
    }
}
