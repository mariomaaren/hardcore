package org.ssoggy.ssoggysouls.command;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.ssoggy.ssoggysouls.util.MessageUtil;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * runDbTask must run the body and, when the body throws (e.g. the database went away
 * mid-query), report command-error-database to the sender on the main thread instead
 * of letting the exception vanish into the CompletableFuture.
 */
class RunDbTaskTest {

    private static void waitFor(AtomicBoolean flag, String message) {
        long deadline = System.currentTimeMillis() + 5000;
        while (!flag.get() && System.currentTimeMillis() < deadline) {
            try {
                Thread.sleep(10);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        org.junit.jupiter.api.Assertions.assertTrue(flag.get(), message);
    }

    private CommandSourceStack sourceWithServer() {
        CommandSourceStack source = mock(CommandSourceStack.class);
        MinecraftServer server = mock(MinecraftServer.class);
        when(source.getServer()).thenReturn(server);
        doAnswer(inv -> {
            inv.getArgument(0, Runnable.class).run();
            return null;
        }).when(server).execute(any(Runnable.class));
        return source;
    }

    @Test
    void bodyRunsAndNoErrorIsSentOnSuccess() {
        CommandSourceStack source = sourceWithServer();
        AtomicBoolean ran = new AtomicBoolean(false);

        CommandRegistration.runDbTask(source, () -> ran.set(true));

        waitFor(ran, "body should have run");
        org.mockito.Mockito.verify(source, org.mockito.Mockito.after(500).never()).sendFailure(any(Component.class));
    }

    @Test
    void exceptionIsReportedToSenderInsteadOfVanishing() {
        CommandSourceStack source = sourceWithServer();
        String expected = MessageUtil.get("command-error-database").getString();

        CommandRegistration.runDbTask(source, () -> {
            throw new RuntimeException("simulated database failure");
        });

        ArgumentCaptor<Component> captor = ArgumentCaptor.forClass(Component.class);
        verify(source, org.mockito.Mockito.timeout(2000)).sendFailure(captor.capture());
        assertEquals(expected, captor.getValue().getString());
    }
}
