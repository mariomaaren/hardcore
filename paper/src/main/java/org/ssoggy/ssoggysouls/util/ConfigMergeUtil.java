package org.ssoggy.ssoggysouls.util;

import org.bukkit.configuration.ConfigurationSection;

/**
 * Merges keys that exist in the bundled default config but are missing from a user's
 * existing config (e.g. after an upgrade added new options/messages). Existing user
 * values are never overwritten.
 */
public final class ConfigMergeUtil {

    private ConfigMergeUtil() {
    }

    /**
     * Adds missing keys from {@code defaults} into {@code current}.
     *
     * @return true if anything was added
     */
    public static boolean addMissingKeys(ConfigurationSection currentRoot, ConfigurationSection defaultsRoot, String path) {
        boolean changed = false;
        // Sections at `path`; contains/set always go through the roots with absolute paths
        ConfigurationSection current = path.isEmpty() ? currentRoot : currentRoot.getConfigurationSection(path);
        ConfigurationSection defaults = path.isEmpty() ? defaultsRoot : defaultsRoot.getConfigurationSection(path);
        if (defaults == null) {
            return false;
        }
        for (String key : defaults.getKeys(false)) {
            String full = path.isEmpty() ? key : path + "." + key;
            if (!currentRoot.contains(full)) {
                currentRoot.set(full, defaults.get(key)); // value lookup is relative to this section
                changed = true;
            } else if (defaults.isConfigurationSection(key) && current != null && current.isConfigurationSection(key)) {
                changed |= addMissingKeys(currentRoot, defaultsRoot, full);
            }
        }
        return changed;
    }
}
