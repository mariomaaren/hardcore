package org.ssoggy.ssoggysouls.util;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.ssoggy.ssoggysouls.SSoggySouls;
import org.ssoggy.ssoggysouls.listener.LimboServerListener;
import org.ssoggy.ssoggysouls.listener.MainServerListener;

import java.io.File;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DeathTransitionUtilTest {

    private MockedStatic<Bukkit> mockedBukkit;
    private MockedStatic<TitleUtil> titleUtilMock;
    private MockedStatic<SoundFxUtil> soundFxMock;
    private MockedStatic<ServerTransferUtil> transferUtilMock;

    private SSoggySouls plugin;
    private MainServerListener mainListener;
    private LimboServerListener limboListener;
    private BukkitScheduler scheduler;

    @BeforeAll
    static void loadMessages() {
        MessageUtil.loadMessages(
                org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(
                        new File("src/main/resources/config.yml")));
    }

    @BeforeEach
    void setUp() {
        mockedBukkit = mockStatic(Bukkit.class);
        titleUtilMock = mockStatic(TitleUtil.class);
        soundFxMock = mockStatic(SoundFxUtil.class);
        transferUtilMock = mockStatic(ServerTransferUtil.class);

        plugin = mock(SSoggySouls.class);
        mainListener = mock(MainServerListener.class);
        limboListener = mock(LimboServerListener.class);
        scheduler = mock(BukkitScheduler.class);

        when(plugin.getMainServerListener()).thenReturn(mainListener);
        when(plugin.getLimboServerListener()).thenReturn(limboListener);
        mockedBukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
        when(scheduler.runTaskLater(eq(plugin), any(Runnable.class), anyLong()))
                .thenAnswer(inv -> mock(BukkitTask.class));
    }

    @AfterEach
    void tearDown() {
        mockedBukkit.close();
        titleUtilMock.close();
        soundFxMock.close();
        transferUtilMock.close();
    }

    private Player onlinePlayer() {
        Player player = mock(Player.class);
        when(player.isOnline()).thenReturn(true);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.getName()).thenReturn("DeadPlayer");
        return player;
    }

    @Test
    void offlineTargetIsNoOp() {
        Player player = mock(Player.class);
        when(player.isOnline()).thenReturn(false);

        DeathTransitionUtil.applyDeathTransition(plugin, player);

        verify(player, never()).setGameMode(any());
        limboListener.getClass(); // no interaction expected
    }

    @Test
    void limboServerDelegatesToLimboListener() {
        when(plugin.isLimboServer()).thenReturn(true);
        Player player = onlinePlayer();

        DeathTransitionUtil.applyDeathTransition(plugin, player);

        verify(limboListener).markDead(player);
        verify(player, never()).setGameMode(any());
    }

    @Test
    void singleServerPutsPlayerInSpectator() {
        when(plugin.isLimboServer()).thenReturn(false);
        when(plugin.isSingleServerMode()).thenReturn(true);
        Player player = onlinePlayer();

        DeathTransitionUtil.applyDeathTransition(plugin, player);

        verify(player).setGameMode(GameMode.SPECTATOR);
        verify(mainListener).trackSpectatorForReviveCheck(player.getUniqueId());
        verify(player).sendMessage(MessageUtil.get("death-now-spectator"));
        titleUtilMock.verify(() -> TitleUtil.show(player, "title-final-death"));
    }

    @Test
    void hybridModeRegistersTimeoutTransfer() {
        when(plugin.isLimboServer()).thenReturn(false);
        when(plugin.isSingleServerMode()).thenReturn(false);
        when(plugin.getDeathMode()).thenReturn(SSoggySouls.MODE_HYBRID);
        when(plugin.getHybridTimeoutSeconds()).thenReturn(300);
        Player player = onlinePlayer();

        DeathTransitionUtil.applyDeathTransition(plugin, player);

        verify(player).setGameMode(GameMode.SPECTATOR);
        verify(mainListener).trackSpectatorForReviveCheck(player.getUniqueId());
        verify(mainListener).registerHybridTransfer(eq(player.getUniqueId()), any(BukkitTask.class));
        verify(player).sendMessage(MessageUtil.get("death-hybrid-warning", "timeout", "5m 0s"));
    }

    @Test
    void limboDeathModeSchedulesTransferToLimbo() {
        when(plugin.isLimboServer()).thenReturn(false);
        when(plugin.isSingleServerMode()).thenReturn(false);
        when(plugin.getDeathMode()).thenReturn(SSoggySouls.MODE_LIMBO);
        when(plugin.isSpectatorOnDeath()).thenReturn(true);
        when(plugin.getSendToLimboDelayTicks()).thenReturn(20);
        Player player = onlinePlayer();

        DeathTransitionUtil.applyDeathTransition(plugin, player);

        verify(player).setGameMode(GameMode.SPECTATOR);
        verify(player).sendMessage(MessageUtil.get("death-sent-to-limbo"));
        verify(scheduler).runTaskLater(eq(plugin), any(Runnable.class), eq(20L));
    }
}
