package org.ssoggy.ssoggysouls.util;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Guards against message keys used in code but missing from the platform's
 * message defaults (a missing key renders as an empty message in-game).
 * <p>
 * Covers Paper (config.yml) and the Fabric/Forge/NeoForge loaders
 * (ConfigManager defaults). Message keys are dash-separated identifiers;
 * placeholder names like "lives" or "player" never contain a dash.
 */
class MessageKeyParityTest {

    private static final Pattern MESSAGE_CALL =
            Pattern.compile("MessageUtil\\.(?:get|getNoPrefix|getRaw|getRawString)\\((.*?)\\);", Pattern.DOTALL);
    private static final Pattern TITLE_CALL =
            Pattern.compile("TitleUtil\\.show\\(\\s*\\w+,\\s*\"([^\"]+)\"");
    private static final Pattern STRING_LITERAL = Pattern.compile("\"([a-z0-9]+(?:-[a-z0-9]+)+)\"");
    private static final Pattern LOADER_DEFAULT =
            Pattern.compile("messages\\.put\\(\"([^\"]+)\"");

    private static Path moduleDir(String module) {
        Path direct = Path.of(module);
        if (Files.isDirectory(direct)) return direct;
        return Path.of("..", module);
    }

    /** All dash-separated string literals inside MessageUtil.get*(...) calls in a source tree. */
    private static Set<String> usedKeys(Path srcRoot) throws Exception {
        Set<String> keys = new HashSet<>();
        try (Stream<Path> walk = Files.walk(srcRoot)) {
            for (Path file : walk.filter(p -> p.toString().endsWith(".java")).toList()) {
                String src = Files.readString(file);
                Matcher calls = MESSAGE_CALL.matcher(src);
                while (calls.find()) {
                    Matcher lit = STRING_LITERAL.matcher(calls.group(1));
                    while (lit.find()) keys.add(lit.group(1));
                }
                Matcher titles = TITLE_CALL.matcher(src);
                while (titles.find()) keys.add(titles.group(1));
            }
        }
        return keys;
    }

    @Test
    void paperCodeKeysExistInConfigYml() throws Exception {
        Path paper = moduleDir("paper");
        Set<String> defined = new TreeSet<>();
        YamlConfiguration cfg = new YamlConfiguration();
        try (InputStreamReader reader = new InputStreamReader(
                Files.newInputStream(paper.resolve("src/main/resources/config.yml")), StandardCharsets.UTF_8)) {
            cfg.load(reader);
        }
        var section = cfg.getConfigurationSection("messages");
        assertTrue(section != null, "config.yml has no messages section");
        defined.addAll(section.getKeys(false));

        Set<String> used = usedKeys(paper.resolve("src/main/java"));
        assertTrue(used.size() > 20, "suspiciously few message keys found in paper sources: " + used.size());
        Set<String> missing = new TreeSet<>(used);
        missing.removeAll(defined);
        assertTrue(missing.isEmpty(), "paper code uses message keys missing from config.yml: " + missing);
    }

    @Test
    void loaderCodeKeysExistInConfigManagerDefaults() throws Exception {
        for (String loader : new String[]{"fabric", "forge", "neoforge"}) {
            Path root = moduleDir(loader);
            String configManager = Files.readString(
                    root.resolve("src/main/java/org/ssoggy/ssoggysouls/util/ConfigManager.java"));
            Set<String> defined = new HashSet<>();
            Matcher m = LOADER_DEFAULT.matcher(configManager);
            while (m.find()) defined.add(m.group(1));

            Set<String> used = usedKeys(root.resolve("src/main/java"));
            assertTrue(used.size() > 20, loader + ": suspiciously few message keys found: " + used.size());
            Set<String> missing = new TreeSet<>(used);
            missing.removeAll(defined);
            assertTrue(missing.isEmpty(),
                    loader + " code uses message keys missing from ConfigManager defaults: " + missing);
        }
    }

    @Test
    void noDuplicateMessageKeys() throws Exception {
        // Paper: scan config.yml's messages section for duplicate keys (YAML silently keeps the last one)
        Path paper = moduleDir("paper");
        java.util.List<String> lines = Files.readAllLines(paper.resolve("src/main/resources/config.yml"));
        boolean inMessages = false;
        java.util.Set<String> seen = new HashSet<>();
        java.util.Set<String> dupes = new TreeSet<>();
        for (String line : lines) {
            if (!line.startsWith(" ") && line.contains(":")) {
                inMessages = line.startsWith("messages:");
                continue;
            }
            if (inMessages && line.startsWith("  ") && !line.startsWith("   ") && line.contains(":")) {
                String key = line.substring(2, line.indexOf(':')).trim();
                if (!seen.add(key)) dupes.add(key);
            }
        }
        assertTrue(dupes.isEmpty(), "paper config.yml has duplicate message keys: " + dupes);

        // Loaders: ConfigManager defaults must not put the same key twice
        for (String loader : new String[]{"fabric", "forge", "neoforge"}) {
            String configManager = Files.readString(moduleDir(loader)
                    .resolve("src/main/java/org/ssoggy/ssoggysouls/util/ConfigManager.java"));
            java.util.Set<String> seenL = new HashSet<>();
            java.util.Set<String> dupesL = new TreeSet<>();
            Matcher m = LOADER_DEFAULT.matcher(configManager);
            while (m.find()) {
                if (!seenL.add(m.group(1))) dupesL.add(m.group(1));
            }
            assertTrue(dupesL.isEmpty(), loader + " ConfigManager has duplicate message keys: " + dupesL);
        }
    }

    @Test
    void sharedUxKeysExistOnAllPlatforms() throws Exception {
        String[] sharedKeys = {"limbo-reminder", "title-life-lost", "title-last-life",
                "title-final-death", "title-revived", "revival-structure-incomplete",
                "revival-structure-missing", "first-join-welcome",
                "admin-info-online", "admin-info-offline", "admin-info-gamemode",
                "admin-info-uuid-copy-hint",
                "admin-info-grace", "admin-info-first-join", "admin-grace-remaining",
                "admin-grace-invalid-time",
                "status-self", "status-self-dead", "status-self-grace",
                "status-other-alive", "status-other-dead", "status-other-grace",
                "admin-help-header", "admin-help-footer", "admin-help-line",
                "admin-help-lives-set", "admin-help-lives-give", "admin-help-lives-take",
                "admin-help-grace-set", "admin-help-grace-remove", "admin-help-confirm",
                "admin-help-kill",
                "admin-help-revive", "admin-help-reset", "admin-help-info",
                "admin-help-reload", "admin-help-version", "admin-help-debug",
                "admin-grace-disabled", "admin-grace-expired", "admin-version",
                "admin-grace-none", "admin-grace-active", "admin-grace-overwritten",
                "admin-grace-stacked", "admin-grace-cancelled",
                "admin-confirm-choose", "admin-confirm-overwrite", "admin-confirm-stack",
                "admin-confirm-cancel", "admin-confirm-none-pending", "admin-confirm-expired",
                "admin-confirm-invalid-option",
                "usage-psadmin-grace", "usage-psadmin-grace-set", "usage-psadmin-confirm",
                "confirm-overwrite-hint", "confirm-stack-hint", "confirm-cancel-hint",
                "confirm-overwrite-label", "confirm-stack-label", "confirm-cancel-label",
                "deathlist-header", "deathlist-header-target", "deathlist-empty",
                "head-lore-fallen", "head-lore-place", "head-lore-revive",
                "skull-item-name", "head-item-name",
                "skull-item-lore-desc", "skull-item-lore-use", "extralife-name",
                "extralife-lore-use", "extralife-lore-consumed", "skull-menu-title", "skull-menu-status",
                "skull-menu-died", "skull-menu-click",
                "trust-usage", "trust-self", "ghostmode-updated", "head-placed-down",
                "update-available", "update-download"};

        Path paper = moduleDir("paper");
        YamlConfiguration cfg = new YamlConfiguration();
        try (InputStreamReader reader = new InputStreamReader(
                Files.newInputStream(paper.resolve("src/main/resources/config.yml")), StandardCharsets.UTF_8)) {
            cfg.load(reader);
        }
        var section = cfg.getConfigurationSection("messages");
        for (String key : sharedKeys) {
            assertTrue(section != null && section.contains(key),
                    "paper config.yml missing shared key: " + key);
        }
        for (String loader : new String[]{"fabric", "forge", "neoforge"}) {
            String configManager = Files.readString(moduleDir(loader)
                    .resolve("src/main/java/org/ssoggy/ssoggysouls/util/ConfigManager.java"));
            for (String key : sharedKeys) {
                assertTrue(configManager.contains("messages.put(\"" + key + "\""),
                        loader + " ConfigManager missing shared key: " + key);
            }
        }
    }
}
