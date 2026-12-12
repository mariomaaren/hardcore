package org.ssoggy.ssoggysouls.command;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.ssoggy.ssoggysouls.SSoggySouls;
import org.ssoggy.ssoggysouls.database.DatabaseManager;
import org.ssoggy.ssoggysouls.util.TestSchedulers;

import java.io.File;
import java.util.logging.Logger;

import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AdminCommandDebugTest {

    private MockedStatic<Bukkit> bukkitMock;
    private SSoggySouls plugin;
    private AdminCommand cmd;
    private Command command;

    @BeforeEach
    void setUp() {
        bukkitMock = mockStatic(Bukkit.class);
        org.bukkit.scheduler.BukkitScheduler scheduler = TestSchedulers.immediate();
        bukkitMock.when(Bukkit::getScheduler).thenReturn(scheduler);

        plugin = mock(SSoggySouls.class);
        when(plugin.getDatabaseManager()).thenReturn(mock(DatabaseManager.class));
        when(plugin.getLogger()).thenReturn(Logger.getLogger("test"));
        when(plugin.getDataFolder()).thenReturn(new File("build/tmp/test-admin-debug"));
        when(plugin.isDebugMode()).thenReturn(false);

        cmd = new AdminCommand(plugin);
        command = mock(Command.class);
    }

    @AfterEach
    void tearDown() {
        if (bukkitMock != null) bukkitMock.close();
    }

    @Test
    void versionSubcommandReportsVersionModeAndDatabase() {
        org.ssoggy.ssoggysouls.util.MessageUtil.loadMessages(
                org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(
                        new java.io.File("src/main/resources/config.yml")));
        CommandSender sender = mock(CommandSender.class);
        when(sender.hasPermission("ssoggysouls.admin")).thenReturn(true);
        when(sender.getName()).thenReturn("Admin");
        io.papermc.paper.plugin.configuration.PluginMeta meta = mock(io.papermc.paper.plugin.configuration.PluginMeta.class);
        when(meta.getVersion()).thenReturn("4.6.25");
        when(plugin.getPluginMeta()).thenReturn(meta);
        when(plugin.isLimboServer()).thenReturn(false);
        when(plugin.getDatabaseType()).thenReturn("sqlite");
        when(plugin.isDebugMode()).thenReturn(false);

        cmd.onCommand(sender, command, "psadmin", new String[]{"version"});

        verify(sender).sendMessage(org.ssoggy.ssoggysouls.util.MessageUtil.get("admin-version",
                "version", "4.6.25", "mode", "main", "db", "sqlite", "debug", "off"));
    }

    @Test
    void debugOnTogglesAndPersists() {
        CommandSender sender = mock(CommandSender.class);
        when(sender.hasPermission("ssoggysouls.admin")).thenReturn(true);
        when(sender.getName()).thenReturn("Admin");

        cmd.onCommand(sender, command, "psadmin", new String[]{"debug", "on"});

        verify(plugin).setDebugMode(true);
        verify(sender).sendMessage(eq(org.ssoggy.ssoggysouls.util.MessageUtil.get("admin-debug-toggled", "state", org.ssoggy.ssoggysouls.util.MessageUtil.getRaw("admin-debug-on"))));
    }

    @Test
    void debugOffTogglesOff() {
        CommandSender sender = mock(CommandSender.class);
        when(sender.hasPermission("ssoggysouls.admin")).thenReturn(true);
        when(sender.getName()).thenReturn("Admin");
        when(plugin.isDebugMode()).thenReturn(true);

        cmd.onCommand(sender, command, "psadmin", new String[]{"debug", "off"});

        verify(plugin).setDebugMode(false);
        verify(sender).sendMessage(eq(org.ssoggy.ssoggysouls.util.MessageUtil.get("admin-debug-toggled", "state", org.ssoggy.ssoggysouls.util.MessageUtil.getRaw("admin-debug-off"))));
    }

    @Test
    void debugNoArgsShowsCurrentState() {
        CommandSender sender = mock(CommandSender.class);
        when(sender.hasPermission("ssoggysouls.admin")).thenReturn(true);
        when(sender.getName()).thenReturn("Admin");

        cmd.onCommand(sender, command, "psadmin", new String[]{"debug"});

        verify(sender).sendMessage(eq(org.ssoggy.ssoggysouls.util.MessageUtil.get("admin-debug-status", "state", org.ssoggy.ssoggysouls.util.MessageUtil.getRaw("admin-debug-off"))));
        verify(plugin, org.mockito.Mockito.never()).setDebugMode(org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    void debugInvalidArgShowsUsage() {
        CommandSender sender = mock(CommandSender.class);
        when(sender.hasPermission("ssoggysouls.admin")).thenReturn(true);
        when(sender.getName()).thenReturn("Admin");

        cmd.onCommand(sender, command, "psadmin", new String[]{"debug", "banana"});

        verify(plugin, org.mockito.Mockito.never()).setDebugMode(org.mockito.ArgumentMatchers.anyBoolean());
    }
}
