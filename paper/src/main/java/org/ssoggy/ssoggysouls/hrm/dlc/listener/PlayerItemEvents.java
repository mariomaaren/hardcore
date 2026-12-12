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
import org.ssoggy.ssoggysouls.hrm.dlc.util.RPStatic;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.UUID;

public class PlayerItemEvents implements Listener {
    private static final String KEY_DEATHPOS = "deathpos";
    private static final String KEY_DEATHTIME = "deathtime";
    private static final String KEY_DEATHHOLDER = "deathholder";

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlayerPickup(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player player) {
            ItemMeta meta = event.getItem().getItemStack().getItemMeta();
            if (meta instanceof SkullMeta skull) {
                OfflinePlayer skullOwner = skull.getOwningPlayer();
                if (skullOwner == null) return;

                UUID skullUuid = skullOwner.getUniqueId();
                // Check ghost status by UUID — the owner may be offline, in which case
                // getPlayer() is null and the old check silently skipped the transfer.
                if (GAMEMODESENUM.isGhost(skullUuid)) {
                    UUID playerUuid = player.getUniqueId();

                    RPStatic.DEAD_LOCATIONS.remove(skullUuid);
                    RPStatic.DEAD_HOLDERS.put(skullUuid, playerUuid);
                    // YAML file write: keep it off the main thread (pickup event)
                    String table = skullUuid.toString();
                    String holderId = playerUuid.toString();
                    org.bukkit.Bukkit.getScheduler().runTaskAsynchronously(RPStatic.CLIENT, () -> {
                        RPStatic.DEAD_STORAGE.removeValue(table, KEY_DEATHPOS);
                        RPStatic.DEAD_STORAGE.removeValue(table, KEY_DEATHTIME);
                        RPStatic.DEAD_STORAGE.setValue(table, KEY_DEATHHOLDER, holderId);
                        // Always flush: the deathpos/deathtime removals must persist even
                        // when the holder value was already the same.
                        RPStatic.DEAD_STORAGE.saveConfig();
                    });
                }
            }
        }

    }
}
