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

import org.ssoggy.ssoggysouls.hrm.dlc.enums.GAMEMODESENUM;
import org.ssoggy.ssoggysouls.hrm.dlc.enums.COMMANDOUTPUTENUM;
import org.ssoggy.ssoggysouls.hrm.dlc.util.RPCommandOutput;
import org.ssoggy.ssoggysouls.hrm.dlc.util.RPStatic;
import net.kyori.adventure.text.Component;
import org.ssoggy.ssoggysouls.hrm.dlc.util.Pair;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Skull;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.time.Instant;
import java.util.UUID;

public class BlockEvents implements Listener {
    private static final String KEY_DEATHPOS = "deathpos";
    private static final String KEY_DEATHTIME = "deathtime";
    private static final String KEY_DEATHHOLDER = "deathholder";

    @EventHandler(priority = org.bukkit.event.EventPriority.LOW, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        BlockState state = event.getBlock().getState();
        if (state instanceof Skull skull) {
            OfflinePlayer skullOwner = skull.getOwningPlayer();
            if (skullOwner == null) return;

            Player destroyer = event.getPlayer();
            World world = skull.getWorld();
            UUID uuid = skullOwner.getUniqueId();

            // Feature: When a ghost player's head block is broken, transition tracking from block location to carrier.
            // Ghost check is by UUID so it also works when the owner is offline.
            if (GAMEMODESENUM.isGhost(uuid)) {
                Player destroyed = skullOwner.getPlayer();
                RPStatic.DEAD_LOCATIONS.remove(uuid); // Track ghost location by DEAD_HOLDERS (carried head)
                RPStatic.DEAD_HOLDERS.put(uuid, destroyer.getUniqueId());
                // YAML file write: keep it off the main thread (block event)
                String table = uuid.toString();
                String holderId = destroyer.getUniqueId().toString();
                Bukkit.getScheduler().runTaskAsynchronously(RPStatic.CLIENT, () -> {
                    RPStatic.DEAD_STORAGE.removeValue(table, KEY_DEATHPOS);
                    RPStatic.DEAD_STORAGE.removeValue(table, KEY_DEATHTIME);
                    RPStatic.DEAD_STORAGE.setValue(table, KEY_DEATHHOLDER, holderId);
                    // Always flush so the deathpos/deathtime removals persist even when the
                    // holder value was unchanged.
                    RPStatic.DEAD_STORAGE.saveConfig();
                });

                world.spawnParticle(Particle.SOUL, event.getBlock().getLocation().add(0.5, 1 , 0.5), 1, 0, 0, 0, 0.01);

                // The owner may be offline — only the spectate feedback needs them online
                if (destroyed != null) {
                    destroyed.setGameMode(GameMode.SPECTATOR);
                    destroyed.setSpectatorTarget(destroyer);
                    RPCommandOutput message = new RPCommandOutput();
                    message.success = COMMANDOUTPUTENUM.INFO;
                    message.message = org.ssoggy.ssoggysouls.util.MessageUtil.getRaw("spectate-started", "player", net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().escapeTags(destroyer.getName()));
                    destroyed.sendRichMessage(message.toString());
                    destroyed.sendActionBar(net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection()
                        .deserialize(org.ssoggy.ssoggysouls.util.MessageUtil.getRaw("head-carried-by", "player", net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().escapeTags(destroyer.getName()))));
                }
            }
        }
    }

    @EventHandler(priority = org.bukkit.event.EventPriority.LOW, ignoreCancelled = true)
    public void onBlockPlaced(BlockPlaceEvent event) {
        Block block = event.getBlock();
        if (block.getType() != Material.PLAYER_HEAD) return;

        ItemMeta handMeta = event.getItemInHand().getItemMeta();
        if (handMeta instanceof SkullMeta meta) {
            OfflinePlayer skullOwner = meta.getOwningPlayer();
            if (skullOwner == null) return;

            Location location = block.getLocation();
            World world = location.getWorld();
            UUID uuid = skullOwner.getUniqueId();
            Instant now = Instant.now();
            Player ownerPlayer = skullOwner.getPlayer();

            world.spawnParticle(Particle.SOUL, event.getBlock().getLocation().add(0.5, 0.5, 0.5), 1, 0, 0, 0, 0.005);

            if (ownerPlayer == null || GAMEMODESENUM.getPlayerGameMode(ownerPlayer) != GAMEMODESENUM.GHOSTMODE) {
                return;
            }

            // Run after MONITOR listeners so successful ritual revives can update gamemode first.
            Bukkit.getScheduler().runTaskLater(RPStatic.CLIENT, () -> {
                String uuidString = uuid.toString();

                if (!ownerPlayer.isOnline() || GAMEMODESENUM.getPlayerGameMode(ownerPlayer) != GAMEMODESENUM.GHOSTMODE) {
                    RPStatic.DEAD_LOCATIONS.remove(uuid);
                    RPStatic.DEAD_HOLDERS.remove(uuid);
                    // YAML file write: keep it off the main thread
                    Bukkit.getScheduler().runTaskAsynchronously(RPStatic.CLIENT, () -> {
                        RPStatic.DEAD_STORAGE.removeValue(uuidString, KEY_DEATHHOLDER);
                        RPStatic.DEAD_STORAGE.removeValue(uuidString, KEY_DEATHPOS);
                        RPStatic.DEAD_STORAGE.removeValue(uuidString, KEY_DEATHTIME);
                        RPStatic.DEAD_STORAGE.saveConfig();
                    });
                    return;
                }

                RPStatic.DEAD_HOLDERS.remove(uuid);
                RPStatic.DEAD_LOCATIONS.put(uuid, Pair.of(location, now));
                // YAML file write: keep it off the main thread
                String deathPosValue = location.getBlockX() + "$" + location.getBlockY() + "$"
                        + location.getBlockZ() + "$" + world.getName();
                String deathTimeValue = now.toString();
                Bukkit.getScheduler().runTaskAsynchronously(RPStatic.CLIENT, () -> {
                    RPStatic.DEAD_STORAGE.removeValue(uuidString, KEY_DEATHHOLDER);
                    RPStatic.DEAD_STORAGE.setValue(uuidString, KEY_DEATHPOS, deathPosValue);
                    RPStatic.DEAD_STORAGE.setValue(uuidString, KEY_DEATHTIME, deathTimeValue);
                    RPStatic.DEAD_STORAGE.saveConfig();
                });
            }, 1L);

        }
    }
}
