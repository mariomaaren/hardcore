package org.ssoggy.ssoggysouls.hrm.dlc.listener;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerMoveEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.ssoggy.ssoggysouls.hrm.dlc.enums.COMMANDOUTPUTENUM;
import org.ssoggy.ssoggysouls.hrm.dlc.enums.GAMEMODESENUM;
import org.ssoggy.ssoggysouls.hrm.dlc.util.RPStatic;
import org.ssoggy.ssoggysouls.hrm.dlc.util.RPStorage;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GhostModeEventsTest {

    private MockedStatic<Bukkit> mockedBukkit;
    private GhostModeEvents listener;
    private Player player;
    private UUID uuid;
    private World world;

    @BeforeEach
    void setUp() {
        org.ssoggy.ssoggysouls.util.MessageUtil.loadMessages(
                org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(
                        new java.io.File("src/main/resources/config.yml")));
        mockedBukkit = mockStatic(Bukkit.class);

        listener = new GhostModeEvents();
        player = mock(Player.class);
        uuid = UUID.randomUUID();
        world = mock(World.class);
        when(player.getUniqueId()).thenReturn(uuid);
        when(player.getName()).thenReturn("Ghost");
        when(player.hasPermission("ssoggysouls.bypass")).thenReturn(false);
        when(player.getGameMode()).thenReturn(org.bukkit.GameMode.SPECTATOR);
        when(player.getWorld()).thenReturn(world);
        // far-away current location (out of the 16-block leash radius)
        when(player.getLocation()).thenReturn(new Location(world, 1000, 64, 0));

        // ghost state + persisted death location (GHOST_PLAYERS is private; set via reflection
        // because GAMEMODESENUM.setPlayerGameMode touches org.bukkit.Sound, which has no
        // registry in unit tests)
        setGhost(uuid, true);
        RPStatic.DEAD_LOCATIONS = new ConcurrentHashMap<>();
        RPStatic.DEAD_LOCATIONS.put(uuid, org.ssoggy.ssoggysouls.hrm.dlc.util.Pair.of(
                new Location(world, 0, 64, 0), Instant.now()));
        RPStatic.DEAD_HOLDERS = new ConcurrentHashMap<>();
        RPStatic.DEAD_STORAGE = mock(RPStorage.class);
        when(RPStatic.DEAD_STORAGE.getValue(anyString(), anyString())).thenReturn(null);
        RPStatic.CONFIG_TIMERS = new ConcurrentHashMap<>();
        RPStatic.CONFIG_TIMERS.put("spectator-headrestrict-radius", 16);
        RPStatic.CONFIG_RULES = new ConcurrentHashMap<>();
    }

    @AfterEach
    void tearDown() {
        setGhost(uuid, false);
        RPStatic.DEAD_LOCATIONS = null;
        RPStatic.DEAD_HOLDERS = null;
        RPStatic.DEAD_STORAGE = null;
        RPStatic.CONFIG_TIMERS = null;
        RPStatic.CONFIG_RULES = null;
        if (mockedBukkit != null) mockedBukkit.close();
    }

    @SuppressWarnings("unchecked")
    private static void setGhost(UUID uuid, boolean ghost) {
        try {
            java.lang.reflect.Field f = GAMEMODESENUM.class.getDeclaredField("GHOST_PLAYERS");
            f.setAccessible(true);
            java.util.Set<UUID> ghosts = (java.util.Set<UUID>) f.get(null);
            if (ghost) ghosts.add(uuid); else ghosts.remove(uuid);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private PlayerMoveEvent moveEvent() {
        PlayerMoveEvent event = mock(PlayerMoveEvent.class);
        when(event.getPlayer()).thenReturn(player);
        when(event.hasChangedBlock()).thenReturn(true);
        when(event.getTo()).thenReturn(new Location(world, 1000, 64, 0));
        return event;
    }

    @Test
    void leashTeleportsEveryMoveButThrottlesFeedback() {
        listener.onPlayerMove(moveEvent());
        listener.onPlayerMove(moveEvent());

        // pull-back teleport still runs on every offending move
        verify(player, times(2)).teleportAsync(any(Location.class));
        // but sound + chat warning only fire once per 2s window
        verify(player, times(1)).playSound(any(Player.class), eq("item.chorus_fruit_teleport"), eq(1f), eq(0f));
        verify(player, times(1)).sendRichMessage(anyString());
    }

    @Test
    void leashCancelsTheMoveEvent() {
        PlayerMoveEvent event = moveEvent();
        listener.onPlayerMove(event);
        verify(event).setCancelled(true);
    }
}
