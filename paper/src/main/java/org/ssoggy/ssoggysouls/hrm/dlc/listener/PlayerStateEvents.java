/*
RevivePlus by Cera and Jakeccz
Copyright (C) 2026 Commune

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.

This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
GNU General Public License for more details.

You should have received a copy of the GNU General Public License
along with RevivePlus.  If not, see <https://www.gnu.org/licenses/>
 */

package org.ssoggy.ssoggysouls.hrm.dlc.listener;

import org.ssoggy.ssoggysouls.SSoggySouls;
import org.ssoggy.ssoggysouls.hrm.dlc.enums.GAMEMODESENUM;
import org.ssoggy.ssoggysouls.hrm.dlc.enums.STATSENUM;
import org.ssoggy.ssoggysouls.hrm.dlc.enums.COMMANDOUTPUTENUM;
import org.ssoggy.ssoggysouls.hrm.dlc.util.RPCommandOutput;
import org.ssoggy.ssoggysouls.hrm.dlc.util.RPStatic;
import org.ssoggy.ssoggysouls.hrm.dlc.util.RPStats;
import org.ssoggy.ssoggysouls.hrm.dlc.util.Pair;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;

import java.time.Instant;
import java.util.UUID;

public class PlayerStateEvents implements Listener {
    private static final String KEY_DEATHPOS = "deathpos";
    private static final String KEY_DEATHTIME = "deathtime";
    private static final String KEY_DEATHHOLDER = "deathholder";

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player player = event.getPlayer();
        World world = player.getWorld();

        // ssoggysouls.bypass = bypass ALL death mechanics, including the DLC ghost state
        if (player.hasPermission("ssoggysouls.bypass")) {
            return;
        }

        if (!RPStatic.PLUGIN_HMODE) {
            return;
        }

        if (Boolean.TRUE.equals(RPStatic.CONFIG_RULES.getOrDefault("lose-inventory", false))) {
            event.getDrops().clear();
        }

        int minHeight = world.getMinHeight();
        int maxHeight = world.getMaxHeight();
        Location location = player.getLocation();
        Location deathPos = new Location(world, location.getBlockX(), Math.clamp(location.getY(), minHeight, maxHeight - 1),
                location.getZ());
        String[] dimensionName = world.getKey().asString().split(":");
        if (dimensionName.length < 2) {
            dimensionName = new String[] { "minecraft", dimensionName[0] };
        }
        RPCommandOutput deathMessage = new RPCommandOutput();
        deathMessage.success = COMMANDOUTPUTENUM.INFO;
        deathMessage.message = "<red>--- <bold>You have died!</bold> ---</red>\n<gray>Reclaim your loot at</gray> <click:copy_to_clipboard:'%d %d %d'><hover:show_text:'<gray>Click to copy coordinates</gray>'><gold><bold>X%d Y%d Z%d</bold></gold></hover></click> <gray>inside</gray> %s:<gold><bold>%s</bold></gold>"
                .formatted(
                        deathPos.getBlockX(), deathPos.getBlockY(), deathPos.getBlockZ(),
                        deathPos.getBlockX(), deathPos.getBlockY(), deathPos.getBlockZ(),
                        dimensionName[0], dimensionName[1]
                );
        player.sendRichMessage(deathMessage.toString());
        world.playSound(deathPos, Sound.ITEM_TRIDENT_THUNDER, SoundCategory.PLAYERS, 2, -2);
        world.playSound(deathPos, Sound.ENTITY_PIGLIN_DEATH, SoundCategory.PLAYERS, 2, -2);
        world.spawnParticle(Particle.DAMAGE_INDICATOR, deathPos, 100, 0.2, 0.4, 0.2);

        GAMEMODESENUM gamemode = GAMEMODESENUM.getPlayerGameMode(player);

        if (gamemode == GAMEMODESENUM.GHOSTMODE) {
            return;
        }

        if (gamemode == GAMEMODESENUM.CREATIVE
                && !Boolean.TRUE.equals(RPStatic.CONFIG_RULES.getOrDefault("creative-players-drop-heads", false))) {
            return;
        }

        Instant now = Instant.now();
        UUID uuid = player.getUniqueId();
        RPStatic.DEAD_LOCATIONS.put(uuid, Pair.of(deathPos, now));
        // Persist off the main thread: this is a YAML file write during the death event
        final String uuidStr = uuid.toString();
        final String deathPosValue = deathPos.getBlockX() + "$" + deathPos.getBlockY() + "$" + deathPos.getBlockZ() + "$"
                + deathPos.getWorld().getName();
        final String deathTimeValue = now.toString();
        Bukkit.getScheduler().runTaskAsynchronously(RPStatic.CLIENT, () -> {
            boolean changed = RPStatic.DEAD_STORAGE.setValueIfChanged(uuidStr, KEY_DEATHPOS, deathPosValue);
            changed |= RPStatic.DEAD_STORAGE.setValueIfChanged(uuidStr, KEY_DEATHTIME, deathTimeValue);
            if (changed) {
                RPStatic.DEAD_STORAGE.saveConfig();
            }
        });

        RPStats stats = new RPStats(uuid);
        stats.incrementStat(STATSENUM.DEATHS, 1);

        Player killer = player.getKiller();
        if (killer != null) {
            RPStats killerStats = new RPStats(killer.getUniqueId());
            killerStats.incrementStat(STATSENUM.KILLS, 1);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        Pair<Location, Instant> death = RPStatic.DEAD_LOCATIONS.get(uuid);
        // Only ghosts respawn at their death spot; players who still have lives keep
        // their normal (bed / respawn anchor / world spawn) respawn location.
        if (death == null || !isGhostRespawn(player)) {
            return;
        }
        event.setRespawnLocation(aboveVoid(death.getLeft()));
    }

    private static boolean isGhostRespawn(Player player) {
        if (GAMEMODESENUM.getPlayerGameMode(player) == GAMEMODESENUM.GHOSTMODE) {
            return true;
        }
        // In-memory outcome from the death flow: no blocking DB call during respawn, and no
        // stale "alive" read before the final death is saved. If the outcome is still
        // pending the normal spawn is used; ghost restrictions pull the ghost back on move.
        SSoggySouls plugin = SSoggySouls.getInstance();
        return plugin != null && plugin.getMainServerListener() != null
                && plugin.getMainServerListener().isFinalDeathRespawnPending(player.getUniqueId());
    }

    /** Death positions are clamped to minHeight; respawning there drops the ghost into the void. */
    private static Location aboveVoid(Location loc) {
        World world = loc.getWorld();
        if (world == null || loc.getY() > world.getMinHeight()) {
            return loc;
        }
        org.bukkit.block.Block top = world.getHighestBlockAt(loc.getBlockX(), loc.getBlockZ());
        return top.getType().isSolid() ? top.getLocation().add(0.5, 1, 0.5) : world.getSpawnLocation();
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (GAMEMODESENUM.getPlayerGameMode(player) == GAMEMODESENUM.GHOSTMODE) {
            GAMEMODESENUM.setPlayerGameMode(player, GAMEMODESENUM.GHOSTMODE);
        }
    }

    @EventHandler
    private void onGameModeChanged(PlayerGameModeChangeEvent event) {
        Player player = event.getPlayer();
        if (player.hasPermission("ssoggysouls.bypass")) {
            return;
        }
        switch (event.getCause()) {
            case HARDCORE_DEATH:
                event.setCancelled(true);
                GAMEMODESENUM.setPlayerGameMode(player, GAMEMODESENUM.GHOSTMODE); // Uses the HRPXGAMEMODE class
                break;
            case COMMAND:
                event.setCancelled(true);
                GAMEMODESENUM.setPlayerGameMode(player, event.getNewGameMode()); // Uses the GameMode class
                break;
            default:
                break;
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerRevived(PlayerGameModeChangeEvent event) {
        if (event.getNewGameMode() != GameMode.SURVIVAL) {
            return;
        }

        Player player = event.getPlayer();
        if (player.hasPermission("ssoggysouls.bypass")) {
            return;
        }
        // Run next tick so the SURVIVAL transition is fully applied before clearing DLC
        // ghost state.
        Bukkit.getScheduler().runTask(RPStatic.CLIENT, () -> {
            if (!player.isOnline() || player.getGameMode() != GameMode.SURVIVAL) {
                return;
            }
            if (GAMEMODESENUM.getPlayerGameMode(player) != GAMEMODESENUM.GHOSTMODE) {
                return;
            }

            UUID uuid = player.getUniqueId();
            GAMEMODESENUM.setPlayerGameMode(player, GAMEMODESENUM.SURVIVAL);
            RPStatic.DEAD_LOCATIONS.remove(uuid);
            RPStatic.DEAD_HOLDERS.remove(uuid);
            // YAML file write: keep it off the main thread
            String uuidStr = uuid.toString();
            Bukkit.getScheduler().runTaskAsynchronously(RPStatic.CLIENT, () -> {
                boolean c1 = RPStatic.DEAD_STORAGE.hasValue(uuidStr, KEY_DEATHPOS);
                boolean c2 = RPStatic.DEAD_STORAGE.hasValue(uuidStr, KEY_DEATHTIME);
                boolean c3 = RPStatic.DEAD_STORAGE.hasValue(uuidStr, KEY_DEATHHOLDER);
                if (c1 || c2 || c3) {
                    RPStatic.DEAD_STORAGE.removeValue(uuidStr, KEY_DEATHPOS);
                    RPStatic.DEAD_STORAGE.removeValue(uuidStr, KEY_DEATHTIME);
                    RPStatic.DEAD_STORAGE.removeValue(uuidStr, KEY_DEATHHOLDER);
                    RPStatic.DEAD_STORAGE.saveConfig();
                }
            });
        });
    }
}
