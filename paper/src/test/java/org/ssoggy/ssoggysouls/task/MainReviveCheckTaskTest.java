package org.ssoggy.ssoggysouls.task;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.ssoggy.ssoggysouls.SSoggySouls;
import org.ssoggy.ssoggysouls.database.DatabaseManager;

import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class MainReviveCheckTaskTest {

    private MockedStatic<Bukkit> mockedBukkit;
    private SSoggySouls plugin;
    private DatabaseManager db;
    private BukkitScheduler scheduler;
    private Logger logger;

    @BeforeEach
    void setUp() {
        mockedBukkit = mockStatic(Bukkit.class);
        plugin = mock(SSoggySouls.class);
        db = mock(DatabaseManager.class);
        scheduler = mock(BukkitScheduler.class);
        logger = mock(Logger.class);

        when(plugin.getDatabaseManager()).thenReturn(db);
        when(plugin.getLogger()).thenReturn(logger);
        mockedBukkit.when(Bukkit::getScheduler).thenReturn(scheduler);

        doAnswer(invocation -> {
            Runnable runnable = invocation.getArgument(1);
            runnable.run();
            return null;
        }).when(scheduler).runTaskAsynchronously(eq(plugin), any(Runnable.class));

        doAnswer(invocation -> {
            Runnable runnable = invocation.getArgument(1);
            runnable.run();
            return null;
        }).when(scheduler).runTask(eq(plugin), any(Runnable.class));
    }

    @AfterEach
    void tearDown() {
        if (mockedBukkit != null) {
            mockedBukkit.close();
        }
    }

    @Test
    void testDeadSpectatorGetsReminderWhenIntervalEnabled() {
        MainReviveCheckTask task = new MainReviveCheckTask(plugin);
        UUID uuid = UUID.randomUUID();

        org.bukkit.configuration.file.FileConfiguration cfg =
                mock(org.bukkit.configuration.file.FileConfiguration.class);
        when(cfg.getInt("limbo.reminder-interval-seconds", 15)).thenReturn(15);
        when(plugin.getConfig()).thenReturn(cfg);

        Player mockPlayer = mock(Player.class);
        when(mockPlayer.getUniqueId()).thenReturn(uuid);
        when(mockPlayer.isOnline()).thenReturn(true);
        when(mockPlayer.getGameMode()).thenReturn(GameMode.SPECTATOR);
        when(mockPlayer.hasPermission(anyString())).thenReturn(false);
        mockedBukkit.when(() -> Bukkit.getPlayer(uuid)).thenReturn(mockPlayer);

        task.addSpectator(uuid);
        when(db.arePlayersDead(any())).thenReturn(Map.of(uuid, true));
        task.run();

        verify(mockPlayer).sendActionBar(any(net.kyori.adventure.text.Component.class));
    }

    @Test
    void testDeadSpectatorGetsNoReminderWhenDisabled() {
        MainReviveCheckTask task = new MainReviveCheckTask(plugin);
        UUID uuid = UUID.randomUUID();

        org.bukkit.configuration.file.FileConfiguration cfg =
                mock(org.bukkit.configuration.file.FileConfiguration.class);
        when(cfg.getInt("limbo.reminder-interval-seconds", 15)).thenReturn(0);
        when(plugin.getConfig()).thenReturn(cfg);

        Player mockPlayer = mock(Player.class);
        when(mockPlayer.getUniqueId()).thenReturn(uuid);
        when(mockPlayer.isOnline()).thenReturn(true);
        when(mockPlayer.getGameMode()).thenReturn(GameMode.SPECTATOR);
        when(mockPlayer.hasPermission(anyString())).thenReturn(false);
        mockedBukkit.when(() -> Bukkit.getPlayer(uuid)).thenReturn(mockPlayer);

        task.addSpectator(uuid);
        when(db.arePlayersDead(any())).thenReturn(Map.of(uuid, true));
        task.run();

        verify(mockPlayer, never()).sendActionBar(any(net.kyori.adventure.text.Component.class));
    }

    @Test
    void testAddRemoveSpectator() {
        MainReviveCheckTask task = new MainReviveCheckTask(plugin);
        UUID uuid = UUID.randomUUID();

        Player mockPlayer = mock(Player.class);
        when(mockPlayer.getUniqueId()).thenReturn(uuid);
        when(mockPlayer.getGameMode()).thenReturn(GameMode.SPECTATOR);
        when(mockPlayer.hasPermission(anyString())).thenReturn(false);
        mockedBukkit.when(() -> Bukkit.getPlayer(uuid)).thenReturn(mockPlayer);

        task.addSpectator(uuid);

        when(db.arePlayersDead(any())).thenReturn(Map.of(uuid, true));
        task.run();

        verify(db).arePlayersDead(any());

        task.removeSpectator(uuid);
        task.run();

        verify(db, times(1)).arePlayersDead(any()); // No new calls
    }

    @Test
    void testRevivedSpectatorRestored() {
        MainReviveCheckTask task = new MainReviveCheckTask(plugin);
        UUID uuid = UUID.randomUUID();

        Player mockPlayer = mock(Player.class);
        when(mockPlayer.getUniqueId()).thenReturn(uuid);
        when(mockPlayer.isOnline()).thenReturn(true);
        when(mockPlayer.getName()).thenReturn("SpectatorUser");
        when(mockPlayer.getGameMode()).thenReturn(GameMode.SPECTATOR);
        when(mockPlayer.hasPermission(anyString())).thenReturn(false);
        mockedBukkit.when(() -> Bukkit.getPlayer(uuid)).thenReturn(mockPlayer);

        task.addSpectator(uuid);

        when(db.arePlayersDead(any())).thenReturn(Map.of(uuid, false));
        task.run();

        verify(mockPlayer).setGameMode(GameMode.SURVIVAL);
    }

    @Test
    void testRevivedSpectatorUsesSilentRestoreWhenListenerPresent() {
        MainReviveCheckTask task = new MainReviveCheckTask(plugin);
        UUID uuid = UUID.randomUUID();

        org.ssoggy.ssoggysouls.listener.MainServerListener listener =
                mock(org.ssoggy.ssoggysouls.listener.MainServerListener.class);
        when(plugin.getMainServerListener()).thenReturn(listener);

        Player mockPlayer = mock(Player.class);
        when(mockPlayer.getUniqueId()).thenReturn(uuid);
        when(mockPlayer.isOnline()).thenReturn(true);
        when(mockPlayer.getName()).thenReturn("SpectatorUser");
        when(mockPlayer.getGameMode()).thenReturn(GameMode.SPECTATOR);
        when(mockPlayer.hasPermission(anyString())).thenReturn(false);
        mockedBukkit.when(() -> Bukkit.getPlayer(uuid)).thenReturn(mockPlayer);

        task.addSpectator(uuid);

        when(db.arePlayersDead(any())).thenReturn(Map.of(uuid, false));
        task.run();

        // Silent restore (not a raw setGameMode that the gamemode listener would
        // misread as an external HRM revive) — includes the revive cooldown.
        verify(listener).restoreSpectatorSilently(mockPlayer);
        verify(mockPlayer, never()).setGameMode(any());
    }
}
