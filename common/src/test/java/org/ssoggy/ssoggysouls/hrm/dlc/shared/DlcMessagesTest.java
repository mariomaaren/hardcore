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
}
