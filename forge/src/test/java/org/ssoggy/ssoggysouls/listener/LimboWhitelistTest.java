package org.ssoggy.ssoggysouls.listener;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LimboWhitelistTest {

    @Test
    void extraCommandWithSlashMatches() {
        assertTrue(LimboServerListener.matchesExtraAllowedCommand("/spawn", List.of("/spawn")));
    }

    @Test
    void extraCommandWithoutSlashMatches() {
        assertTrue(LimboServerListener.matchesExtraAllowedCommand("/home", List.of("home")));
    }

    @Test
    void caseInsensitiveAndWhitespaceTolerant() {
        assertTrue(LimboServerListener.matchesExtraAllowedCommand("/deathlist", List.of("  DeathList ")));
    }

    @Test
    void unrelatedCommandDoesNotMatch() {
        assertFalse(LimboServerListener.matchesExtraAllowedCommand("/home", List.of("/spawn")));
    }

    @Test
    void prefixIsNotEnough() {
        assertFalse(LimboServerListener.matchesExtraAllowedCommand("/home2", List.of("/home")));
    }

    @Test
    void nullAndEmptyEntriesIgnored() {
        assertFalse(LimboServerListener.matchesExtraAllowedCommand("/spawn", null));
        assertFalse(LimboServerListener.matchesExtraAllowedCommand("/spawn", java.util.Arrays.asList("", "  ", null)));
    }
}
