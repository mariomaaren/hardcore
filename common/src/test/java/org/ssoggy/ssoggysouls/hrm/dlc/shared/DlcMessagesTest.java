package org.ssoggy.ssoggysouls.hrm.dlc.shared;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DlcMessagesTest {

    @AfterEach
    void resetProvider() {
        DlcMessages.setProvider(null);
    }

    @Test
    void fallsBackToEnglishDefaultsWithoutProvider() {
        assertEquals("You have blocked Steve", DlcMessages.get("trust-blocked", "target", "Steve"));
        assertEquals("Please use /trust <action> [player]", DlcMessages.get("trust-usage"));
    }

    @Test
    void providerOverridesAndReceivesReplacements() {
        DlcMessages.setProvider((key, args) -> {
            if ("trust-blocked".equals(key)) {
                return DlcMessages.apply("Geblockt: %target%", args);
            }
            return null; // fall back
        });
        assertEquals("Geblockt: Steve", DlcMessages.get("trust-blocked", "target", "Steve"));
        assertEquals("You cannot target yourself", DlcMessages.get("trust-self"));
    }

    @Test
    void applyReplacesPairs() {
        assertEquals("Set foo to 3", DlcMessages.apply("Set %key% to %value%", "key", "foo", "value", 3));
        assertEquals("no replacements", DlcMessages.apply("no replacements"));
    }

    @Test
    void everyFallbackKeyHasARealEnglishDefault() throws Exception {
        // Parse the case keys straight from the source so a new key without a
        // fallback string (which would render as the raw key in-game) fails the build.
        java.nio.file.Path src = java.nio.file.Path.of(
                "src/main/java/org/ssoggy/ssoggysouls/hrm/dlc/shared/DlcMessages.java");
        java.util.Set<String> keys = new java.util.TreeSet<>();
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("case \"([a-z0-9-]+)\" ->").matcher(java.nio.file.Files.readString(src));
        while (m.find()) keys.add(m.group(1));
        org.junit.jupiter.api.Assertions.assertTrue(keys.size() > 20, "suspiciously few fallback keys: " + keys.size());
        for (String key : keys) {
            String value = DlcMessages.get(key);
            org.junit.jupiter.api.Assertions.assertNotEquals(key, value,
                    "fallback for '" + key + "' is missing (renders as the raw key)");
            org.junit.jupiter.api.Assertions.assertFalse(value.isBlank(),
                    "fallback for '" + key + "' is blank");
        }
    }
}
