package org.ssoggy.ssoggysouls.command;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.ssoggy.ssoggysouls.SSoggySouls;
import org.ssoggy.ssoggysouls.database.DatabaseManager;
import org.ssoggy.ssoggysouls.model.PlayerData;
import org.ssoggy.ssoggysouls.util.AdminLogger;
import org.ssoggy.ssoggysouls.util.MessageUtil;
import org.ssoggy.ssoggysouls.util.TabFooterUtil;

import java.io.File;
import java.util.UUID;
import java.util.logging.Logger;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AdminCommandCoreTest {

    private MockedStatic<Bukkit> bukkitMock;
    private MockedStatic<AdminLogger> adminLoggerMock;
    private MockedStatic<TabFooterUtil> tabFooterMock;

    private SSoggySouls plugin;
    private DatabaseManager db;
    private AdminCommand cmd;
    private Command command;
    private CommandSender sender;

    @BeforeAll
    static void loadMessages() {
        MessageUtil.loadMessages(
                org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(
                        new File("src/main/resources/config.yml")));
    }

    @BeforeEach
    void setUp() {
        bukkitMock = mockStatic(Bukkit.class);
        adminLoggerMock = mockStatic(AdminLogger.class);
        tabFooterMock = mockStatic(TabFooterUtil.class);

        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        plugin = mock(SSoggySouls.class);
        db = mock(DatabaseManager.class);
        when(plugin.getDatabaseManager()).thenReturn(db);
        when(plugin.getLogger()).thenReturn(Logger.getLogger("test"));
        when(plugin.getDataFolder()).thenReturn(new File("build/tmp/test-admin-core"));
        when(plugin.isDebugMode()).thenReturn(false);
        when(plugin.getMaxLives()).thenReturn(5);
        when(plugin.getDefaultLives()).thenReturn(2);
        when(plugin.getGracePeriodMillis()).thenReturn(0L);

        doAnswer(inv -> {
            inv.getArgument(1, Runnable.class).run();
            return mock(BukkitTask.class);
        }).when(scheduler).runTaskAsynchronously(eq(plugin), any(Runnable.class));
        doAnswer(inv -> {
            inv.getArgument(1, Runnable.class).run();
            return mock(BukkitTask.class);
        }).when(scheduler).runTask(eq(plugin), any(Runnable.class));
        doAnswer(inv -> mock(BukkitTask.class)).when(scheduler)
                .runTaskLater(eq(plugin), any(Runnable.class), anyLong());
        bukkitMock.when(Bukkit::getScheduler).thenReturn(scheduler);

        cmd = new AdminCommand(plugin);
        command = mock(Command.class);
        sender = mock(CommandSender.class);
        when(sender.hasPermission("ssoggysouls.admin")).thenReturn(true);
        when(sender.getName()).thenReturn("Admin");
    }

    @AfterEach
    void tearDown() {
        bukkitMock.close();
        adminLoggerMock.close();
        tabFooterMock.close();
    }

    private PlayerData data(UUID uuid, String name, int lives, boolean dead) {
        PlayerData d = mock(PlayerData.class);
        when(d.getUuid()).thenReturn(uuid);
        when(d.getUsername()).thenReturn(name);
        when(d.getLives()).thenReturn(lives);
        when(d.isDead()).thenReturn(dead);
        when(d.getGraceUntil()).thenReturn(0L);
        when(d.getLastDeath()).thenReturn(0L);
        when(d.getDeaths()).thenReturn(0);
        return d;
    }

    @Test
    void livesSetClampsToMaxLives() {
        UUID uuid = UUID.randomUUID();
        PlayerData pd = data(uuid, "Bob", 2, false);
        when(db.getPlayerByName("Bob")).thenReturn(pd);

        cmd.onCommand(sender, command, "psadmin", new String[]{"lives", "set", "Bob", "99"});

        verify(db).setLives(uuid, 5);
        verify(sender).sendMessage(MessageUtil.get("admin-lives-updated",
                "player", "Bob", "action", "set", "lives", 5));
    }

    @Test
    void livesTakeToZeroMarksDead() {
        UUID uuid = UUID.randomUUID();
        PlayerData pd = data(uuid, "Bob", 1, false);
        when(db.getPlayerByName("Bob")).thenReturn(pd);

        cmd.onCommand(sender, command, "psadmin", new String[]{"lives", "take", "Bob", "5"});

        verify(db).setLives(uuid, 0);
        verify(sender).sendMessage(MessageUtil.get("admin-now-dead", "player", "Bob"));
    }

    @Test
    void livesGiveAddsUpToMax() {
        UUID uuid = UUID.randomUUID();
        PlayerData pd = data(uuid, "Bob", 4, false);
        when(db.getPlayerByName("Bob")).thenReturn(pd);

        cmd.onCommand(sender, command, "psadmin", new String[]{"lives", "give", "Bob", "5"});

        verify(db).setLives(uuid, 5);
    }

    @Test
    void livesUnknownPlayerReportsNotFound() {
        when(db.getPlayerByName("Ghost")).thenReturn(null);

        cmd.onCommand(sender, command, "psadmin", new String[]{"lives", "set", "Ghost", "3"});

        verify(sender).sendMessage(MessageUtil.get("revive-player-not-found", "player", "Ghost"));
        verify(db, never()).setLives(any(), eq(0));
    }

    @Test
    void livesInvalidActionShowsUsage() {
        cmd.onCommand(sender, command, "psadmin", new String[]{"lives", "yeet", "Bob", "3"});

        org.mockito.ArgumentCaptor<net.kyori.adventure.text.Component> cap =
                org.mockito.ArgumentCaptor.forClass(net.kyori.adventure.text.Component.class);
        // console sender gets the plain usage line via sendMessage
        verify(sender).sendMessage(any(String.class));
    }

    @Test
    void resetRestoresDefaultLives() {
        UUID uuid = UUID.randomUUID();
        PlayerData pd = data(uuid, "Bob", 0, true);
        when(db.getPlayerByName("Bob")).thenReturn(pd);

        cmd.onCommand(sender, command, "psadmin", new String[]{"reset", "Bob"});

        verify(db).savePlayer(any(PlayerData.class));
        verify(sender).sendMessage(MessageUtil.get("admin-reset", "player", "Bob", "lives", 2));
        adminLoggerMock.verify(() -> AdminLogger.log(eq(plugin), eq("Admin"), contains("reset Bob")));
    }

    @Test
    void infoShowsPlayerHeader() {
        UUID uuid = UUID.randomUUID();
        PlayerData pd = data(uuid, "Bob", 3, false);
        when(db.getPlayerByName("Bob")).thenReturn(pd);

        cmd.onCommand(sender, command, "psadmin", new String[]{"info", "Bob"});

        verify(sender).sendMessage(contains("Bob"));
    }

    @Test
    void infoShowsReviveCooldownWhenActive() {
        UUID uuid = UUID.randomUUID();
        PlayerData pd = data(uuid, "Bob", 3, false);
        when(db.getPlayerByName("Bob")).thenReturn(pd);

        org.ssoggy.ssoggysouls.listener.MainServerListener listener =
                mock(org.ssoggy.ssoggysouls.listener.MainServerListener.class);
        when(listener.getReviveCooldownRemainingSeconds(uuid)).thenReturn(20L);
        when(plugin.getMainServerListener()).thenReturn(listener);

        cmd.onCommand(sender, command, "psadmin", new String[]{"info", "Bob"});

        verify(sender).sendMessage(MessageUtil.get("admin-info-cooldown",
                "time", org.ssoggy.ssoggysouls.util.TimeUtil.formatTime(20000L)));
    }

    @Test
    void infoHidesReviveCooldownWhenNoneActive() {
        UUID uuid = UUID.randomUUID();
        PlayerData pd = data(uuid, "Bob", 3, false);
        when(db.getPlayerByName("Bob")).thenReturn(pd);
        when(plugin.getMainServerListener()).thenReturn(null);

        cmd.onCommand(sender, command, "psadmin", new String[]{"info", "Bob"});

        verify(sender, never()).sendMessage(org.mockito.ArgumentMatchers.argThat(
                (String s) -> s != null && s.contains("Revive protection")));
    }

    @Test
    void killOnAlreadyDeadPlayerReportsIt() {
        UUID uuid = UUID.randomUUID();
        PlayerData pd = data(uuid, "Bob", 0, true);
        when(db.getPlayerByName("Bob")).thenReturn(pd);

        cmd.onCommand(sender, command, "psadmin", new String[]{"kill", "Bob"});

        verify(sender).sendMessage(MessageUtil.get("admin-already-dead", "player", "Bob"));
        verify(db, never()).setLives(any(), eq(0));
    }
}
