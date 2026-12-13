package org.ssoggy.ssoggysouls.util;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VersionUtilTest {

    @Test
    void testParseVersionPart() {
        assertEquals(1, VersionUtil.parseVersionPart("1"));
        assertEquals(10, VersionUtil.parseVersionPart("10"));
        assertEquals(2, VersionUtil.parseVersionPart("v2"));
        assertEquals(3, VersionUtil.parseVersionPart("beta3"));
        assertEquals(0, VersionUtil.parseVersionPart(""));
        assertEquals(0, VersionUtil.parseVersionPart("abc"));
    }

    @ParameterizedTest
    @CsvSource({
        "1.0.1, 1.0.0, true",
        "1.1.0, 1.0.0, true",
        "2.0.0, 1.0.0, true",
        "1.0.0, 1.0.0, false",
        "1.0.0, 1.0.1, false",
        "1.0.0, 1.1.0, false",
        "1.0.0, 2.0.0, false",
        "1.0.0.1, 1.0.0, true",
        "1.0.0, 1.0.0.1, false",
        "4.6.26, 4.6.25, true",
        "v4.6.26, 4.6.25, true",
        "4.10.0, 4.9.9, true",
        "4.9.9, 4.10.0, false"
    })
    void testIsNewerVersion(String latest, String current, boolean expected) {
        assertEquals(expected, VersionUtil.isNewerVersion(latest, current));
    }

    @Test
    void testIsNewerVersionHandlesNullishParts() {
        // Non-numeric garbage in either side must not throw; it just counts as 0
        assertFalse(VersionUtil.isNewerVersion("beta", "1.0.0"));
        assertTrue(VersionUtil.isNewerVersion("1.0.0", "beta"));
    }
}
