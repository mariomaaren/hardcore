package org.ssoggy.ssoggysouls.listener;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.ssoggy.ssoggysouls.SSoggySouls;
import org.ssoggy.ssoggysouls.database.DatabaseManager;
import org.ssoggy.ssoggysouls.model.PlayerData;
import org.ssoggy.ssoggysouls.util.MessageUtil;
import org.ssoggy.ssoggysouls.task.MainReviveCheckTask;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MainServerListenerTest {

    private MockedStatic<Bukkit> mockedBukkit;
    private SSoggySouls plugin;
    private MainReviveCheckTask reviveCheckTask;
    private MainServerListener listener;
    private Player player;
    private UUID uuid;

    @BeforeEach
    void setUp() {
        // Load the real bundled messages so key-based assertions are stable regardless of test order
        org.ssoggy.ssoggysouls.util.MessageUtil.loadMessages(
                org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(
                        new java.io.File("src/main/resources/config.yml")));
        mockedBukkit = mockStatic(Bukkit.class);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        when(scheduler.runTask(any(Plugin.class), any(Runnable.class))).thenAnswer(inv -> {
            inv.getArgument(1, Runnable.class).run();
            return null;
        });
        when(scheduler.runTaskLater(any(Plugin.class), any(Runnable.class), anyLong())).thenAnswer(inv -> {
            inv.getArgument(1, Runnable.class).run();
            return null;
        });
        when(scheduler.runTaskAsynchronously(any(Plugin.class), any(Runnable.class))).thenAnswer(inv -> {
            inv.getArgument(1, Runnable.class).run();
            return null;
        });
        when(scheduler.runTaskLaterAsynchronously(any(Plugin.class), any(Runnable.class), anyLong())).thenAnswer(inv -> {
            inv.getArgument(1, Runnable.class).run();
            return null;
        });
        mockedBukkit.when(Bukkit::getScheduler).thenReturn(scheduler);

        plugin = mock(SSoggySouls.class);
        DatabaseManager db = mock(DatabaseManager.class);
        when(plugin.getDatabaseManager()).thenReturn(db);
        when(plugin.getDeathMode()).thenReturn(SSoggySouls.MODE_HYBRID);
        when(plugin.getHybridTimeoutSeconds()).thenReturn(300);
        when(plugin.getReviveCooldownSeconds()).thenReturn(30);
        when(plugin.isDebugMode()).thenReturn(false);
        when(plugin.isSingleServerMode()).thenReturn(false);

        reviveCheckTask = mock(MainReviveCheckTask.class);
        listener = new MainServerListener(plugin, reviveCheckTask);

        player = mock(Player.class);
        uuid = UUID.randomUUID();
        when(player.getUniqueId()).thenReturn(uuid);
        when(player.getName()).thenReturn("Tester");
        when(player.hasPermission("ssoggysouls.bypass")).thenReturn(false);
        when(player.isOnline()).thenReturn(true);
        when(player.getGameMode()).thenReturn(GameMode.SPECTATOR);
    }

    @AfterEach
    void tearDown() {
        if (mockedBukkit != null) mockedBukkit.close();
    }

    @Test
    void deathDuringReviveCooldownIsIgnoredAndRespawnRestoresSurvival() {
        // Simulate a just-revived spectator (grants the cooldown)
        listener.restoreSpectatorSilently(player);
        verify(player).setGameMode(GameMode.SURVIVAL);

        // A death during the cooldown must not consume a life
        PlayerDeathEvent death = mock(PlayerDeathEvent.class);
        when(death.getEntity()).thenReturn(player);
        listener.onPlayerDeath(death);
        verify(player).sendMessage(contains(org.ssoggy.ssoggysouls.util.MessageUtil.get("death-cooldown")));
        assertFalse(listener.isFinalDeathRespawnPending(uuid));

        // The respawn after a protected death restores survival without exiling
        PlayerRespawnEvent respawn = mock(PlayerRespawnEvent.class);
        when(respawn.getPlayer()).thenReturn(player);
        listener.onPlayerRespawn(respawn);
        verify(player, never()).sendMessage(contains(org.ssoggy.ssoggysouls.util.MessageUtil.get("death-sent-to-limbo")));
    }

    @Test
    void returningJoinSendsStatusWhenEnabled() throws java.sql.SQLException {
        DatabaseManager db = plugin.getDatabaseManager();
        PlayerData data = mock(PlayerData.class);
        when(data.getUsername()).thenReturn("Tester");
        when(data.getLastSeen()).thenReturn(0L);
        when(data.isDead()).thenReturn(false);
        when(data.isInGracePeriod(0L)).thenReturn(false);
        when(data.getLives()).thenReturn(3);
        when(data.getDeaths()).thenReturn(4);
        when(db.getPlayerStrict(uuid)).thenReturn(data);
        when(plugin.isJoinStatusMessage()).thenReturn(true);
        when(plugin.getGracePeriodMillis()).thenReturn(0L);

        PlayerJoinEvent join = mock(PlayerJoinEvent.class);
        when(join.getPlayer()).thenReturn(player);
        listener.onPlayerJoin(join);

        verify(player).sendMessage(MessageUtil.get("status-self", "lives", 3, "deaths", 4));
    }

    @Test
    void returningJoinSkipsStatusWhenDisabled() throws java.sql.SQLException {
        DatabaseManager db = plugin.getDatabaseManager();
        PlayerData data = mock(PlayerData.class);
        when(data.getUsername()).thenReturn("Tester");
        when(data.getLastSeen()).thenReturn(0L);
        when(data.isDead()).thenReturn(false);
        when(db.getPlayerStrict(uuid)).thenReturn(data);
        when(plugin.isJoinStatusMessage()).thenReturn(false);
        when(plugin.getGracePeriodMillis()).thenReturn(0L);

        PlayerJoinEvent join = mock(PlayerJoinEvent.class);
        when(join.getPlayer()).thenReturn(player);
        listener.onPlayerJoin(join);

        verify(player, never()).sendMessage(contains("Lives:"));
    }

    @Test
    void cancelHybridTransferAlsoCancelsCountdown() throws Exception {
        org.bukkit.scheduler.BukkitTask task = mock(org.bukkit.scheduler.BukkitTask.class);
        listener.registerHybridTransfer(uuid, task);

        java.lang.reflect.Field countdowns = MainServerListener.class.getDeclaredField("hybridCountdowns");
        countdowns.setAccessible(true);
        java.lang.reflect.Field deadlines = MainServerListener.class.getDeclaredField("hybridDeadlines");
        deadlines.setAccessible(true);
        @SuppressWarnings("unchecked")
        java.util.Map<UUID, org.bukkit.scheduler.BukkitTask> countdownMap =
                (java.util.Map<UUID, org.bukkit.scheduler.BukkitTask>) countdowns.get(listener);
        @SuppressWarnings("unchecked")
        java.util.Map<UUID, Long> deadlineMap = (java.util.Map<UUID, Long>) deadlines.get(listener);
        countdownMap.put(uuid, mock(org.bukkit.scheduler.BukkitTask.class));
        deadlineMap.put(uuid, System.currentTimeMillis());

        listener.cancelHybridTransfer(uuid);

        verify(task).cancel();
        assertTrue(countdownMap.isEmpty());
        assertTrue(deadlineMap.isEmpty());
    }

    @Test
    void cancelHybridTransferAlsoHidesBossBar() throws Exception {
        org.bukkit.scheduler.BukkitTask task = mock(org.bukkit.scheduler.BukkitTask.class);
        listener.registerHybridTransfer(uuid, task);

        org.bukkit.boss.BossBar bar = mock(org.bukkit.boss.BossBar.class);
        org.bukkit.scheduler.BukkitTask barTask = mock(org.bukkit.scheduler.BukkitTask.class);

        java.lang.reflect.Field bars = MainServerListener.class.getDeclaredField("hybridBossBars");
        bars.setAccessible(true);
        java.lang.reflect.Field barTasks = MainServerListener.class.getDeclaredField("hybridBossBarTasks");
        barTasks.setAccessible(true);
        @SuppressWarnings("unchecked")
        java.util.Map<UUID, org.bukkit.boss.BossBar> barMap =
                (java.util.Map<UUID, org.bukkit.boss.BossBar>) bars.get(listener);
        @SuppressWarnings("unchecked")
        java.util.Map<UUID, org.bukkit.scheduler.BukkitTask> barTaskMap =
                (java.util.Map<UUID, org.bukkit.scheduler.BukkitTask>) barTasks.get(listener);
        barMap.put(uuid, bar);
        barTaskMap.put(uuid, barTask);

        listener.cancelHybridTransfer(uuid);

        verify(bar).removeAll();
        verify(barTask).cancel();
        assertTrue(barMap.isEmpty());
        assertTrue(barTaskMap.isEmpty());
    }

    @Test
    void firstJoinSendsWelcomeWithStartingLives() throws java.sql.SQLException {
        DatabaseManager db = plugin.getDatabaseManager();
        when(db.getPlayerStrict(uuid)).thenReturn(null); // first join: no record yet
        when(plugin.isWelcomeMessage()).thenReturn(true);
        when(plugin.getDefaultLives()).thenReturn(2);
        when(plugin.getGracePeriodMillis()).thenReturn(0L);

        PlayerJoinEvent join = mock(PlayerJoinEvent.class);
        when(join.getPlayer()).thenReturn(player);
        listener.onPlayerJoin(join);

        verify(db).savePlayer(any());
        verify(player).sendMessage(contains("Welcome"));
        verify(player).sendMessage(contains("2 lives"));
    }

    @Test
    void firstJoinSkipsWelcomeWhenDisabled() throws java.sql.SQLException {
        DatabaseManager db = plugin.getDatabaseManager();
        when(db.getPlayerStrict(uuid)).thenReturn(null);
        when(plugin.isWelcomeMessage()).thenReturn(false);
        when(plugin.getDefaultLives()).thenReturn(2);
        when(plugin.getGracePeriodMillis()).thenReturn(0L);

        PlayerJoinEvent join = mock(PlayerJoinEvent.class);
        when(join.getPlayer()).thenReturn(player);
        listener.onPlayerJoin(join);

        verify(db).savePlayer(any());
        verify(player, never()).sendMessage(contains("Welcome"));
    }

    @Test
    void quitClearsPendingDeathState() {
        listener.restoreSpectatorSilently(player); // sets cooldown + clears state
        PlayerQuitEvent quit = mock(PlayerQuitEvent.class);
        when(quit.getPlayer()).thenReturn(player);
        listener.onPlayerQuit(quit);

        // After quit, a death is no longer ignored by a stale cooldown: the flow runs
        // (mock DB reports the player dead, so the final-death path engages)
        PlayerDeathEvent death = mock(PlayerDeathEvent.class);
        when(death.getEntity()).thenReturn(player);
        listener.onPlayerDeath(death);
        verify(player, never()).sendMessage(contains(org.ssoggy.ssoggysouls.util.MessageUtil.get("death-cooldown")));
    }
}
