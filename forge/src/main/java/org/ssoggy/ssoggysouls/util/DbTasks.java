package org.ssoggy.ssoggysouls.util;

import java.util.concurrent.CompletableFuture;

/**
 * Helpers for running database work off the main thread without letting
 * failures vanish into a {@link CompletableFuture}.
 */
public final class DbTasks {

    private DbTasks() {
    }

    /**
     * Runs a background database task and logs any failure with {@code what} as
     * context, so a database hiccup is visible in the server log.
     *
     * @param what short description of the task, used in the log message
     * @param body the task to run
     */
    public static void runDbLogged(String what, Runnable body) {
        CompletableFuture.runAsync(() -> {
            try {
                body.run();
            } catch (Exception e) {
                org.ssoggy.ssoggysouls.SSoggySoulsMod.LOGGER.error("Async task '" + what + "' failed", e);
            }
        });
    }
    /**
     * Returns the online player names sorted case-insensitively, for stable tab-completion.
     */
    public static java.util.List<String> sortedNames(String[] names) {
        return java.util.Arrays.stream(names).sorted(String.CASE_INSENSITIVE_ORDER).toList();
    }

}
