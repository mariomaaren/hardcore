package org.ssoggy.ssoggysouls.hrm.dlc.shared;

/**
 * Message lookup for the DLC (RevivalPlus) shared code in this module, which has no
 * access to a platform message store. Loaders install a {@link Provider} backed by their
 * ConfigManager message map; when no provider is installed (unit tests, plain JVM use)
 * the built-in English defaults below are returned, so behavior is unchanged.
 */
public final class DlcMessages {

    public interface Provider {
        /** @return the localized message for {@code key} with {@code replacements} applied, or null to use the fallback */
        String get(String key, Object... replacements);
    }

    private static volatile Provider provider;

    private DlcMessages() {
    }

    public static void setProvider(Provider newProvider) {
        provider = newProvider;
    }

    public static String get(String key, Object... replacements) {
        Provider p = provider;
        if (p != null) {
            String value = p.get(key, replacements);
            if (value != null) {
                return value;
            }
        }
        return apply(fallback(key), replacements);
    }

    /** Applies {@code %name%} replacement pairs to a template. */
    public static String apply(String template, Object... replacements) {
        String out = template;
        for (int i = 0; i + 1 < replacements.length; i += 2) {
            out = out.replace("%" + replacements[i] + "%", String.valueOf(replacements[i + 1]));
        }
        return out;
    }

    private static String fallback(String key) {
        return switch (key) {
            case "trust-usage" -> "Please use /trust <action> [player]";
            case "trust-self" -> "You cannot target yourself";
            case "trust-already-blocked" -> "You already blocked %target%";
            case "trust-blocked" -> "You have blocked %target%";
            case "trust-none" -> "You have no relations with %target%";
            case "trust-revoked" -> "You no longer trust %target%";
            case "trust-already" -> "You have already entrusted %target%";
            case "trust-blocked-you" -> "Player has you blocked.";
            case "trust-friends" -> "You are now friends with %target%";
            case "trust-friends-target" -> "You are now friends with %player%";
            case "trust-granted" -> "You have now entrusted %target%";
            case "trust-list-header" -> "--- Trust List ---";
            case "trust-list-empty" -> "Your trust list is empty.";
            case "trust-list-entry" -> "- %player%: %relation%";
            case "trust-players-only" -> "This command can only be run by a player.";
            case "trust-player-not-found" -> "Player not found: %player%";
            case "deathlist-empty" -> "There are no public deaths currently.";
            case "deathlist-header" -> "Here is a list of all the current public deaths";
            case "deathlist-header-target" -> "Deaths of %player%";
            case "ghostmode-console-usage" -> "Please use /ghostmode <player> from console.";
            case "ghostmode-not-found" -> "Online player not found: %player%";
            case "ghostmode-updated" -> "Updated %player% gamemode to GhostMode!";
            case "config-reloaded" -> "Reloaded SSoggySouls config.";
            case "config-unknown-group" -> "Unknown config group: %group%";
            case "config-unknown-gamerule" -> "Unknown gamerule: %key%";
            case "config-unknown-timer" -> "Unknown timer: %key%";
            case "config-unknown-structure" -> "Unknown structure block tag: %key%";
            case "config-invalid-block" -> "Invalid block id.";
            case "config-edit-usage" -> "Use add, remove, or reset.";
            case "config-set" -> "Set %key% to %value%";
            case "config-value" -> "%key%: %value%";
            case "config-updated" -> "Updated %key%: %values%";
            case "config-timer-not-number" -> "[RevivalPlus] Timer value must be a number. Click to fix: ";
            case "config-missing-args" -> "Please use ";
            case "revivalconfig-prefix" -> "[RevivalPlus] ";
            case "revivalconfig-usage" -> "/revivalconfig <structure|gamerule|timer|reload>";
            default -> key;
        };
    }
}
