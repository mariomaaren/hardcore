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

import com.destroystokyo.paper.event.player.PlayerStopSpectatingEntityEvent;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.ssoggy.ssoggysouls.hrm.dlc.enums.GAMEMODESENUM;
import org.ssoggy.ssoggysouls.hrm.dlc.enums.COMMANDOUTPUTENUM;
import org.ssoggy.ssoggysouls.hrm.dlc.util.RPCommandOutput;
import org.ssoggy.ssoggysouls.hrm.dlc.util.RPStatic;
import org.ssoggy.ssoggysouls.hrm.dlc.util.Pair;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.UUID;

public class GhostModeEvents implements Listener {
    // Leash feedback (sound/particles/chat) is throttled like on the loaders; the
    // pull-back teleport itself still runs on every move so the leash stays tight.
    private static final long LEASH_FEEDBACK_INTERVAL_MS = 2000L;
    private static final java.util.Map<UUID, Long> LAST_LEASH_FEEDBACK_MS = new java.util.concurrent.ConcurrentHashMap<>();

    private void cancelEventIfGhostMode(Player player, org.bukkit.event.Cancellable event) {
        if (player.hasPermission("ssoggysouls.bypass")) return;
        if (GAMEMODESENUM.getPlayerGameMode(player) == GAMEMODESENUM.GHOSTMODE) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlayerDropItem(PlayerDropItemEvent event) {
        cancelEventIfGhostMode(event.getPlayer(), event);
    }
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlayerAttack(PrePlayerAttackEntityEvent event) {
        if (event.getPlayer().hasPermission("ssoggysouls.bypass")) return;
        if (GAMEMODESENUM.getPlayerGameMode(event.getPlayer()) == GAMEMODESENUM.GHOSTMODE) {
            event.setCancelled(true);
        }
    }
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.getHand() == EquipmentSlot.OFF_HAND) return;
        cancelEventIfGhostMode(event.getPlayer(), event);
    }
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlayerInteractEntity(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;

        Player player = event.getPlayer();
        if (player.hasPermission("ssoggysouls.bypass")) return;
        Entity target = event.getRightClicked();
        if (GAMEMODESENUM.getPlayerGameMode(player) == GAMEMODESENUM.GHOSTMODE) {
            player.setGameMode(GameMode.SPECTATOR);
            player.setSpectatorTarget(target);
            RPCommandOutput message = new RPCommandOutput();
            message.success = COMMANDOUTPUTENUM.INFO;
            message.message = org.ssoggy.ssoggysouls.util.MessageUtil.getRaw("spectate-started", "player", net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().escapeTags(target.getName()));
            player.sendRichMessage(message.toString());
            event.setCancelled(true);
        }
    }
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlayerExitSpectating(PlayerStopSpectatingEntityEvent event) {
        Player player = event.getPlayer();
        if (player.hasPermission("ssoggysouls.bypass")) return;
        if (GAMEMODESENUM.getPlayerGameMode(player) == GAMEMODESENUM.GHOSTMODE && player.getGameMode() == GameMode.SPECTATOR) {
            player.setGameMode(GameMode.ADVENTURE);
        }
    }
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlayerMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();

        if (player.hasPermission("ssoggysouls.bypass")) return;

        if (GAMEMODESENUM.getPlayerGameMode(player) != GAMEMODESENUM.GHOSTMODE) {
            return;
        }

        if (!event.hasChangedBlock()) { // Ignore rotational differences
            return;
        }

        UUID uuid = player.getUniqueId();
        Location playerLocation = player.getLocation();
        Pair<Location, Instant> pair = RPStatic.DEAD_LOCATIONS.get(uuid);

        Location deadLocation = getLocation(pair, uuid, player); // See method below
        if (deadLocation == null) return;

        double maxDistance = RPStatic.CONFIG_TIMERS.getOrDefault("spectator-headrestrict-radius", 16);
        // distanceSquared throws across worlds; a ghost in another world is always pulled back
        boolean otherWorld = !java.util.Objects.equals(deadLocation.getWorld(), playerLocation.getWorld());
        if (otherWorld || deadLocation.distanceSquared(playerLocation) >= (maxDistance * maxDistance)) {
            deadLocation.setYaw(player.getYaw());
            deadLocation.setPitch(player.getPitch());
            player.teleportAsync(deadLocation); // Note: radius could gradually increase over time in a future iteration

            // Teleport every move, but throttle the noisy feedback (matches the loaders)
            long feedbackNow = System.currentTimeMillis();
            Long lastFeedback = LAST_LEASH_FEEDBACK_MS.get(uuid);
            if (lastFeedback != null && feedbackNow - lastFeedback < LEASH_FEEDBACK_INTERVAL_MS) {
                event.setCancelled(true);
                return;
            }
            LAST_LEASH_FEEDBACK_MS.put(uuid, feedbackNow);

            if (Boolean.TRUE.equals(RPStatic.CONFIG_RULES.getOrDefault("ghost-mode-particles", false))) {
                player.spawnParticle(org.bukkit.Particle.DRAGON_BREATH, deadLocation, 50, 0, 1, 0, 0.2);
            }

            // String sound key instead of the Sound enum: the enum needs a live registry
            player.playSound(player, "item.chorus_fruit_teleport", 1, 0);
            RPCommandOutput message = new RPCommandOutput();
            message.success = COMMANDOUTPUTENUM.FALSE;
            message.message = org.ssoggy.ssoggysouls.util.MessageUtil.getRaw("ghost-leash-warning");
            player.sendRichMessage(message.toString());
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onPlayerQuit(org.bukkit.event.player.PlayerQuitEvent event) {
        LAST_LEASH_FEEDBACK_MS.remove(event.getPlayer().getUniqueId());
    }

    private @Nullable Location getLocation(Pair<Location, Instant> pair, UUID uuid, Player player) {
        if (RPStatic.DEAD_HOLDERS.containsKey(uuid)) {
            UUID holder = RPStatic.DEAD_HOLDERS.get(uuid);
            if (holder == null) return null;

            Player onlineHolder = Bukkit.getPlayer(holder);
            if (onlineHolder != null) {
                return onlineHolder.getLocation();
            }
            return player.getServer().getOfflinePlayer(holder).getLocation();
        }

        String holder = RPStatic.DEAD_STORAGE.getValue(uuid.toString(), "deathholder");

        if (holder != null) {
            try {
                UUID holderUuid = UUID.fromString(holder);
                RPStatic.DEAD_HOLDERS.put(uuid, holderUuid);
                Player onlineHolder = Bukkit.getPlayer(holderUuid);
                if (onlineHolder != null) {
                    return onlineHolder.getLocation();
                }
                Location offlineLocation = Bukkit.getOfflinePlayer(holderUuid).getLocation();
                if (offlineLocation != null) {
                    return offlineLocation;
                }
            } catch (IllegalArgumentException ignored) {
                // Invalid UUID string in storage
            }
        }

        if (pair != null) return pair.getLeft();

        String savedTime = RPStatic.DEAD_STORAGE.getValue(uuid.toString(), "deathtime");
        String savedPos = RPStatic.DEAD_STORAGE.getValue(uuid.toString(), "deathpos");
        if (savedPos == null || savedTime == null) {
            return null;
        }

        String[] split = savedPos.split("\\$");
        if (split.length < 3) {
            return null;
        }

        try {
            World savedWorld = split.length >= 4 ? Bukkit.getWorld(split[3]) : null;
            Location newLocation = new Location(savedWorld != null ? savedWorld : player.getWorld(),
                    (int) Double.parseDouble(split[0]) + 0.5, (int) Double.parseDouble(split[1]) + 0.5, (int) Double.parseDouble(split[2]) + 0.5); // center transforms (e.g. 4.79530 or 4.12405 to 4 to 4.5)
            RPStatic.DEAD_LOCATIONS.put(uuid, Pair.of(newLocation, Instant.parse(savedTime))); // This should be removed when playerhead block is destroyed
            return newLocation;
        } catch (Exception ignored) {
            return null;
        }
    }
}
