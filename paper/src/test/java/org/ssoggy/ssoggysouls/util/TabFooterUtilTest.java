package org.ssoggy.ssoggysouls.util;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.ssoggy.ssoggysouls.SSoggySouls;
import org.ssoggy.ssoggysouls.database.DatabaseManager;
import org.ssoggy.ssoggysouls.model.PlayerData;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TabFooterUtilTest {

    private MockedStatic<Bukkit> mockedBukkit;
    private SSoggySouls plugin;
    private DatabaseManager db;
    private Player player;
    private UUID uuid;

    @BeforeEach
    void setUp() {
        MessageUtil.loadMessages(
                org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(
                        new java.io.File("src/main/resources/config.yml")));
        mockedBukkit = mockStatic(Bukkit.class);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        when(scheduler.runTask(any(Plugin.class), any(Runnable.class))).thenAnswer(inv -> {
            inv.getArgument(1, Runnable.class).run();
            return null;
        });
        when(scheduler.runTaskAsynchronously(any(Plugin.class), any(Runnable.class))).thenAnswer(inv -> {
            inv.getArgument(1, Runnable.class).run();
            return null;
        });
        mockedBukkit.when(Bukkit::getScheduler).thenReturn(scheduler);

        plugin = mock(SSoggySouls.class);
        db = mock(DatabaseManager.class);
        when(plugin.getDatabaseManager()).thenReturn(db);
        when(plugin.getMaxLives()).thenReturn(5);

        player = mock(Player.class);
        uuid = UUID.randomUUID();
        when(player.getUniqueId()).thenReturn(uuid);
        when(player.isOnline()).thenReturn(true);
        mockedBukkit.when(() -> Bukkit.getPlayer(uuid)).thenReturn(player);
    }

    @Test
    void refreshAllBatchesDbReadAndSetsAllFooters() {
        when(plugin.isTabLivesFooterEnabled()).thenReturn(true);
        Player other = mock(Player.class);
        UUID otherUuid = UUID.randomUUID();
        when(other.getUniqueId()).thenReturn(otherUuid);
        when(other.isOnline()).thenReturn(true);
        mockedBukkit.when(Bukkit::getOnlinePlayers).thenReturn(java.util.List.of(player, other));

        PlayerData d1 = mock(PlayerData.class);
        when(d1.getLives()).thenReturn(3);
        when(d1.isDead()).thenReturn(false);
        when(d1.getDeaths()).thenReturn(1);
        PlayerData d2 = mock(PlayerData.class);
        when(d2.getLives()).thenReturn(0);
        when(d2.isDead()).thenReturn(true);
        when(d2.getDeaths()).thenReturn(4);
        when(db.loadMultiple(any())).thenReturn(java.util.Map.of(uuid, d1, otherUuid, d2));

        TabFooterUtil.refreshAll(plugin);

        verify(db).loadMultiple(any());
        verify(player).setPlayerListFooter(contains("3"));
        verify(other).setPlayerListFooter(any(String.class));
    }

    @Test
    void refreshAllClearsFootersWhenDisabled() {
        when(plugin.isTabLivesFooterEnabled()).thenReturn(false);
        mockedBukkit.when(Bukkit::getOnlinePlayers).thenReturn(java.util.List.of(player));

        TabFooterUtil.refreshAll(plugin);

        verify(player).setPlayerListFooter(null);
        verify(db, never()).loadMultiple(any());
    }

    @AfterEach
    void tearDown() {
        if (mockedBukkit != null) mockedBukkit.close();
    }

    @Test
    void refreshSetsLivesFooterWhenEnabled() {
        when(plugin.isTabLivesFooterEnabled()).thenReturn(true);
        PlayerData data = mock(PlayerData.class);
        when(data.getLives()).thenReturn(3);
        when(data.isDead()).thenReturn(false);
        when(db.getPlayer(uuid)).thenReturn(data);

        TabFooterUtil.refresh(plugin, uuid);

        verify(player).setPlayerListFooter(contains("3"));
        verify(player).setPlayerListFooter(contains("5"));
    }

    @Test
    void refreshSetsDeadFooterForDeadPlayer() {
        when(plugin.isTabLivesFooterEnabled()).thenReturn(true);
        PlayerData data = mock(PlayerData.class);
        when(data.getLives()).thenReturn(0);
        when(data.isDead()).thenReturn(true);
        when(db.getPlayer(uuid)).thenReturn(data);

        TabFooterUtil.refresh(plugin, uuid);

        verify(player).setPlayerListFooter(contains("Dead"));
    }

    @Test
    void refreshClearsFooterWhenDisabled() {
        when(plugin.isTabLivesFooterEnabled()).thenReturn(false);

        TabFooterUtil.refresh(plugin, uuid);

        verify(player).setPlayerListFooter((String) null);
        verify(db, never()).getPlayer(any());
    }

    @Test
    void refreshSkipsOfflinePlayer() {
        when(plugin.isTabLivesFooterEnabled()).thenReturn(true);
        when(player.isOnline()).thenReturn(false);
        mockedBukkit.when(() -> Bukkit.getPlayer(uuid)).thenReturn(player);

        TabFooterUtil.refresh(plugin, uuid);

        verify(player, never()).setPlayerListFooter(any(String.class));
    }
}
