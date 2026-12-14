package org.ssoggy.ssoggysouls.command;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.ssoggy.ssoggysouls.SSoggySouls;
import org.ssoggy.ssoggysouls.database.DatabaseManager;
import org.ssoggy.ssoggysouls.util.MessageUtil;
import org.ssoggy.ssoggysouls.util.TestSchedulers;

import java.io.File;
import java.util.List;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AdminCommandHelpTest {

    private MockedStatic<Bukkit> bukkitMock;
    private AdminCommand cmd;
    private Command command;

    @BeforeAll
    static void loadMessages() {
        MessageUtil.loadMessages(
                org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(
                        new File("src/main/resources/config.yml")));
    }

    @BeforeEach
    void setUp() {
        bukkitMock = mockStatic(Bukkit.class);
        org.bukkit.scheduler.BukkitScheduler scheduler = TestSchedulers.immediate();
        bukkitMock.when(Bukkit::getScheduler).thenReturn(scheduler);

        SSoggySouls plugin = mock(SSoggySouls.class);
        when(plugin.getDatabaseManager()).thenReturn(mock(DatabaseManager.class));
        when(plugin.getLogger()).thenReturn(Logger.getLogger("test"));
        when(plugin.getDataFolder()).thenReturn(new File("build/tmp/test-admin-help"));
        when(plugin.isDebugMode()).thenReturn(false);

        cmd = new AdminCommand(plugin);
        command = mock(Command.class);
    }

    @AfterEach
    void tearDown() {
        if (bukkitMock != null) bukkitMock.close();
    }

    @Test
    void helpSubcommandShowsFullHelpPanel() {
        CommandSender sender = mock(CommandSender.class);
        when(sender.hasPermission("ssoggysouls.admin")).thenReturn(true);
        when(sender.getName()).thenReturn("Admin");

        boolean result = cmd.onCommand(sender, command, "psadmin", new String[]{"help"});

        assertTrue(result);
        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(sender, org.mockito.Mockito.atLeastOnce()).sendMessage(captor.capture());
        List<String> sent = captor.getAllValues();
        assertTrue(sent.stream().anyMatch(m -> m.equals(MessageUtil.get("admin-help-header"))),
                "help panel should start with the header");
        assertTrue(sent.stream().anyMatch(m -> m.contains("/psadmin revive <player>")),
                "help panel should list the revive subcommand");
        assertTrue(sent.stream().anyMatch(m -> m.equals(MessageUtil.get("admin-help-footer"))),
                "help panel should end with the footer");
    }

    @Test
    void helpIsTabCompletable() {
        CommandSender sender = mock(CommandSender.class);
        when(sender.hasPermission("ssoggysouls.admin")).thenReturn(true);

        List<String> completions = cmd.onTabComplete(sender, command, "psadmin", new String[]{"h"});

        assertTrue(completions.contains("help"));
    }
}
