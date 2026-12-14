package org.ssoggy.ssoggysouls.util;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DbTasksTest {

    @Test
    void sortedNamesSortsCaseInsensitively() {
        List<String> sorted = DbTasks.sortedNames(new String[]{"charlie", "Alice", "bob"});
        assertEquals(List.of("Alice", "bob", "charlie"), sorted);
    }

    @Test
    void runDbLoggedRunsTheBody() {
        AtomicBoolean ran = new AtomicBoolean(false);
        DbTasks.runDbLogged("test task", () -> ran.set(true));
        long deadline = System.currentTimeMillis() + 5000;
        while (!ran.get() && System.currentTimeMillis() < deadline) {
            try { Thread.sleep(10); } catch (InterruptedException e) { Thread.currentThread().interrupt(); break; }
        }
        assertTrue(ran.get(), "body should have run");
    }

    @Test
    void runDbLoggedSwallowsFailures() {
        // Must not throw even when the body fails; the failure goes to the log.
        DbTasks.runDbLogged("failing task", () -> {
            throw new RuntimeException("simulated database failure");
        });
    }
}
