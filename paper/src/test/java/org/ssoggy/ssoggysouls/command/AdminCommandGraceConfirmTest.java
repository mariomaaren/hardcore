package org.ssoggy.ssoggysouls.command;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.MockitoAnnotations;
import org.ssoggy.ssoggysouls.SSoggySouls;
import org.ssoggy.ssoggysouls.database.DatabaseManager;
import org.ssoggy.ssoggysouls.model.PlayerData;
import org.ssoggy.ssoggysouls.util.AdminLogger;
import org.ssoggy.ssoggysouls.util.CommandUtil;
import org.ssoggy.ssoggysouls.util.MessageUtil;
import org.ssoggy.ssoggysouls.util.PermissionUtil;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.longThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Covers the grace-period confirmation flow (issue #21): setting a grace period on a
 * player who already has one must not overwrite silently — it stores a pending
 * confirmation and /psadmin confirm applies overwrite/stack/cancel.
 */
class AdminCommandGraceConfirmTest {

    @Mock
    private SSoggySouls plugin;
    @Mock
    private DatabaseManager db;
    @Mock
    private Player admin;
    @Mock
    private Command command;
    @Mock
    private BukkitScheduler scheduler;

    private MockedStatic<CommandUtil> commandUtilMock;
    private MockedStatic<PermissionUtil> permissionUtilMock;
    private MockedStatic<AdminLogger> adminLoggerMock;
    private MockedStatic<Bukkit> bukkitMock;
    private AutoCloseable mocks;

    private AdminCommand adminCommand;
    private final UUID targetUuid = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        MessageUtil.loadMessages(
                org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(
                        new java.io.File("src/main/resources/config.yml")));
        mocks = MockitoAnnotations.openMocks(this);
        when(plugin.getDatabaseManager()).thenReturn(db);
        when(plugin.getGracePeriodMillis()).thenReturn(0L);

        commandUtilMock = Mockito.mockStatic(CommandUtil.class);
        commandUtilMock.when(() -> CommandUtil.checkPermission(any(), any())).thenReturn(true);
        permissionUtilMock = Mockito.mockStatic(PermissionUtil.class);
        permissionUtilMock.when(() -> PermissionUtil.isBlockedByLimboOpSecurity(any(), any())).thenReturn(false);
        adminLoggerMock = Mockito.mockStatic(AdminLogger.class);

        bukkitMock = Mockito.mockStatic(Bukkit.class);
        bukkitMock.when(Bukkit::getScheduler).thenReturn(scheduler);
        doAnswer(inv -> { inv.getArgument(1, Runnable.class).run(); return null; })
                .when(scheduler).runTaskAsynchronously(eq(plugin), any(Runnable.class));
        doAnswer(inv -> { inv.getArgument(1, Runnable.class).run(); return null; })
                .when(scheduler).runTask(eq(plugin), any(Runnable.class));
        doAnswer(inv -> null).when(scheduler).runTaskTimerAsynchronously(eq(plugin), any(Runnable.class), anyLong(), anyLong());

        when(admin.getUniqueId()).thenReturn(UUID.randomUUID());
        when(admin.getName()).thenReturn("Admin");

        adminCommand = new AdminCommand(plugin);
    }

    @AfterEach
    void tearDown() throws Exception {
        commandUtilMock.close();
        permissionUtilMock.close();
        adminLoggerMock.close();
        bukkitMock.close();
        mocks.close();
    }

    private PlayerData gracedPlayer() {
        PlayerData data = mock(PlayerData.class);
        when(data.getUuid()).thenReturn(targetUuid);
        when(data.getUsername()).thenReturn("Steve");
        when(data.getGraceUntil()).thenReturn(System.currentTimeMillis() + 3_600_000L);
        when(data.getGraceTimeRemaining(anyLong())).thenReturn("1h");
        when(db.getPlayerByName("Steve")).thenReturn(data);
        return data;
    }

    @Test
    void graceSetWithActiveGraceStoresPendingInsteadOfOverwriting() {
        gracedPlayer();
        adminCommand.onCommand(admin, command, "psadmin", new String[]{"grace", "set", "Steve", "2h"});
        // Must NOT have written the new grace directly
        verify(db, never()).setGraceUntil(eq(targetUuid), anyLong());
        // Player was told a grace period is active and offered the confirm options
        verify(admin).sendMessage(MessageUtil.get("admin-grace-active", "player", "Steve", "time_remaining", "1h"));
        verify(admin).sendMessage(MessageUtil.get("admin-confirm-choose"));
    }

    @Test
    void confirmOverwriteAppliesNewGrace() {
        gracedPlayer();
        adminCommand.onCommand(admin, command, "psadmin", new String[]{"grace", "set", "Steve", "2h"});
        long before = System.currentTimeMillis();
        adminCommand.onCommand(admin, command, "psadmin", new String[]{"confirm", "overwrite"});
        verify(db).setGraceUntil(eq(targetUuid), longThat(v -> v >= before + 2 * 3_600_000L - 5_000L));
    }

    @Test
    void confirmStackAddsToExistingGrace() {
        long existingUntil = System.currentTimeMillis() + 3_600_000L;
        PlayerData data = mock(PlayerData.class);
        when(data.getUuid()).thenReturn(targetUuid);
        when(data.getUsername()).thenReturn("Steve");
        when(data.getGraceUntil()).thenReturn(existingUntil);
        when(data.getGraceTimeRemaining(anyLong())).thenReturn("1h");
        when(db.getPlayerByName("Steve")).thenReturn(data);

        adminCommand.onCommand(admin, command, "psadmin", new String[]{"grace", "set", "Steve", "30m"});
        adminCommand.onCommand(admin, command, "psadmin", new String[]{"confirm", "stack"});
        // stacked on top of the existing end time, not on top of now
        verify(db).setGraceUntil(eq(targetUuid), longThat(v -> v >= existingUntil + 30 * 60_000L - 5_000L));
    }

    @Test
    void confirmCancelLeavesGraceUntouched() {
        gracedPlayer();
        adminCommand.onCommand(admin, command, "psadmin", new String[]{"grace", "set", "Steve", "2h"});
        adminCommand.onCommand(admin, command, "psadmin", new String[]{"confirm", "cancel"});
        verify(db, never()).setGraceUntil(eq(targetUuid), anyLong());
        verify(admin).sendMessage(MessageUtil.get("admin-grace-cancelled"));
    }

    @Test
    void confirmWithoutPendingReportsNonePending() {
        adminCommand.onCommand(admin, command, "psadmin", new String[]{"confirm", "overwrite"});
        verify(admin).sendMessage(MessageUtil.get("admin-confirm-none-pending"));
        verify(db, never()).setGraceUntil(any(UUID.class), anyLong());
    }

    @Test
    void graceSetWithoutActiveGraceAppliesDirectly() {
        PlayerData data = mock(PlayerData.class);
        when(data.getUuid()).thenReturn(targetUuid);
        when(data.getUsername()).thenReturn("Steve");
        when(data.getGraceUntil()).thenReturn(0L);
        when(db.getPlayerByName("Steve")).thenReturn(data);

        long before = System.currentTimeMillis();
        adminCommand.onCommand(admin, command, "psadmin", new String[]{"grace", "set", "Steve", "1h"});
        verify(db).setGraceUntil(eq(targetUuid), longThat(v -> v >= before + 3_600_000L - 5_000L));
    }
}
