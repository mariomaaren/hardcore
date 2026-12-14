package org.ssoggy.ssoggysouls.util;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigMergeUtilTest {

    private static YamlConfiguration yaml(String... lines) {
        YamlConfiguration y = new YamlConfiguration();
        for (String line : lines) {
            String[] kv = line.split("=", 2);
            Object value = kv[1];
            if (kv[1].equalsIgnoreCase("true") || kv[1].equalsIgnoreCase("false")) {
                value = Boolean.parseBoolean(kv[1]);
            } else {
                try {
                    value = Integer.parseInt(kv[1]);
                } catch (NumberFormatException ignored) {
                    // keep as string
                }
            }
            y.set(kv[0], value);
        }
        return y;
    }

    @Test
    void addsMissingKeysRecursively() {
        YamlConfiguration current = yaml("messages.prefix=x", "debug=false");
        YamlConfiguration defaults = yaml(
                "messages.prefix=default",
                "messages.death-life-lost=You lost a life",
                "debug=true",
                "lives.default=2");

        boolean changed = ConfigMergeUtil.addMissingKeys(current, defaults, "");

        assertTrue(changed);
        // new keys added
        assertEquals("You lost a life", current.getString("messages.death-life-lost"));
        assertEquals(2, current.getInt("lives.default"));
        // existing values untouched
        assertEquals("x", current.getString("messages.prefix"));
        assertFalse(current.getBoolean("debug"));
    }

    @Test
    void nothingToAddReturnsFalse() {
        YamlConfiguration current = yaml("a=1", "b.c=2");
        YamlConfiguration defaults = yaml("a=9", "b.c=9");

        assertFalse(ConfigMergeUtil.addMissingKeys(current, defaults, ""));
        assertEquals(1, current.getInt("a"));
        assertEquals(2, current.getInt("b.c"));
    }

    @Test
    void listsAreNotOverwritten() {
        YamlConfiguration current = new YamlConfiguration();
        current.set("limbo-trusted-admins", java.util.List.of("MyAdmin"));
        YamlConfiguration defaults = new YamlConfiguration();
        defaults.set("limbo-trusted-admins", java.util.List.of("OtherAdmin"));

        assertFalse(ConfigMergeUtil.addMissingKeys(current, defaults, ""));
        assertEquals(java.util.List.of("MyAdmin"), current.getStringList("limbo-trusted-admins"));
    }
}
