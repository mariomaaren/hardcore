package org.ssoggy.ssoggysouls.util;

/**
 * Semantic-ish version comparison used by the update checker on every platform.
 * Lives in common so all four UpdateChecker copies share one tested implementation.
 */
public final class VersionUtil {

    private VersionUtil() {
        throw new UnsupportedOperationException("Utility class");
    }

    /**
     * @return true if {@code latest} is a newer dotted version than {@code current}
     *         (e.g. 1.0.1 &gt; 1.0.0; missing parts count as 0; non-numeric suffixes are stripped)
     */
    public static boolean isNewerVersion(String latest, String current) {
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

    /** Strips non-digits from a version part; unparsable/empty parts count as 0. Visible for testing. */
    public static int parseVersionPart(String part) {
        try {
            return Integer.parseInt(part.replaceAll("\\D", ""));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
