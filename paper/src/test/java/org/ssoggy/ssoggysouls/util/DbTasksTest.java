package org.ssoggy.ssoggysouls.util;

import org.bukkit.Server;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * DbTasks.runDbAsync must run the body and, when the body throws (e.g. the database went
 * away mid-query), report the configured command-error-database message to the sender
 * on the main thread instead of letting the exception vanish into the scheduler.
 */
class DbTasksTest {

    private JavaPlugin plugin;
    private CommandSender sender;
    private BukkitScheduler scheduler;
    private Logger logger;

    @BeforeEach
    void setUp() {
        MessageUtil.loadMessages(
                org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(
                        new java.io.File("src/main/resources/config.yml")));
        plugin = mock(JavaPlugin.class);
        sender = mock(CommandSender.class);
        scheduler = TestSchedulers.immediate();
        Server server = mock(Server.class);
        when(server.getScheduler()).thenReturn(scheduler);
        when(plugin.getServer()).thenReturn(server);
        logger = mock(Logger.class);
        when(plugin.getLogger()).thenReturn(logger);
    }

    @Test
    void bodyRunsAndNoErrorIsSentOnSuccess() {
        AtomicBoolean ran = new AtomicBoolean(false);

        DbTasks.runDbAsync(plugin, sender, () -> ran.set(true));

        assertTrue(ran.get(), "body should have run");
        verify(sender, never()).sendMessage(any(String.class));
    }

    @Test
    void exceptionIsReportedToSenderInsteadOfVanishing() {
        DbTasks.runDbAsync(plugin, sender, () -> {
            throw new RuntimeException("simulated database failure");
        });

        verify(sender).sendMessage(contains("Unable to process your request"));
    }

    @Test
    void runDbLoggedExecutesBody() {
        AtomicBoolean ran = new AtomicBoolean(false);

        DbTasks.runDbLogged(plugin, "test task", () -> ran.set(true));

        assertTrue(ran.get(), "body should have run");
    }

    @Test
    void runDbLoggedSwallowsAndLogsFailures() {
        // Must not throw even when the body fails; the failure goes to the plugin log.
        DbTasks.runDbLogged(plugin, "failing task", () -> {
            throw new RuntimeException("simulated database failure");
        });

        verify(logger).warning(contains("failing task"));
    }
}
