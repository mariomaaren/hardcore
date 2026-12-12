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

package org.ssoggy.ssoggysouls.hrm.dlc.util;

import org.bukkit.plugin.java.JavaPlugin;

import org.bukkit.Location;
import org.bukkit.Material;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

@SuppressWarnings({"java:S1104", "java:S1444", "java:S3008", "java:S2386"}) // Intentional: runtime-initialized singletons, not true constants
public class RPStatic {
    private RPStatic() {}
    public static String PREFIX = "<black>[</black><dark_purple>RevivalPlus</dark_purple><black>]</black>";
    public static String PLUGIN_ID;
    public static JavaPlugin CLIENT;
    public static Logger LOGGER;
    public static boolean PLUGIN_HMODE;

    public static RPStorage DEAD_STORAGE;
    public static Map<UUID, Pair<Location, Instant>> DEAD_LOCATIONS;
    public static Map<UUID, UUID> DEAD_HOLDERS;

    public static Map<String, Set<Material>> BLOCK_TAGS;
    public static Map<String, Boolean> CONFIG_RULES;
    public static Map<String, Integer> CONFIG_TIMERS;

    public static RPStorage STATS_STORAGE;
    public static RPStorage SOCIAL_STORAGE;
    public static RPStorage USERNAME_CACHE;

    public static void init(JavaPlugin plugin) {
        RPStatic.PLUGIN_ID = "revivalplus"; // DO NOT CHANGE
        RPStatic.CLIENT = plugin;
        RPStatic.LOGGER = plugin.getLogger();
        RPStatic.PLUGIN_HMODE = plugin.getServer().isHardcore();

        RPStatic.DEAD_STORAGE = new RPStorage(plugin, "deaths.yml");
        // Concurrent: revive/social commands touch these from async tasks while
        // block events touch them on the main thread
        RPStatic.DEAD_HOLDERS = new java.util.concurrent.ConcurrentHashMap<>();
        RPStatic.DEAD_LOCATIONS = new java.util.concurrent.ConcurrentHashMap<>();
        loadPersistedDeaths();

        RPStatic.BLOCK_TAGS = new HashMap<>();
        RPStatic.CONFIG_RULES = new HashMap<>();
        RPStatic.CONFIG_TIMERS = new HashMap<>();

        RPStatic.STATS_STORAGE = new RPStorage(plugin, "stats.yml");
        RPStatic.SOCIAL_STORAGE = new RPStorage(plugin, "social.yml");

        RPStatic.USERNAME_CACHE = new RPStorage(plugin, "usernamecache.yml");
    }

    /**
     * Restores persisted death state (deaths.yml) into the in-memory maps so /deathlist
     * and the ghost leash work right after a restart, not only after each ghost moves.
     */
    private static void loadPersistedDeaths() {
        try {
            for (String table : DEAD_STORAGE.getTables()) {
                java.util.UUID uuid;
                try {
                    uuid = java.util.UUID.fromString(table);
                } catch (IllegalArgumentException ignored) {
                    continue;
                }

                String holder = DEAD_STORAGE.getValue(table, "deathholder");
                if (holder != null) {
                    try {
                        DEAD_HOLDERS.put(uuid, java.util.UUID.fromString(holder));
                    } catch (IllegalArgumentException ignored) {
                        // corrupt holder entry
                    }
                }

                String pos = DEAD_STORAGE.getValue(table, "deathpos");
                String time = DEAD_STORAGE.getValue(table, "deathtime");
                if (pos == null || time == null) continue;
                String[] split = pos.split("\\$");
                if (split.length < 3) continue;
                try {
                    org.bukkit.World world = split.length >= 4 ? org.bukkit.Bukkit.getWorld(split[3]) : null;
                    org.bukkit.Location loc = new org.bukkit.Location(world,
                            Double.parseDouble(split[0]) + 0.5,
                            Double.parseDouble(split[1]) + 0.5,
                            Double.parseDouble(split[2]) + 0.5);
                    DEAD_LOCATIONS.put(uuid, Pair.of(loc, java.time.Instant.parse(time)));
                } catch (Exception ignored) {
                    // corrupt position/time entry
                }
            }
        } catch (Exception e) {
            LOGGER.log(java.util.logging.Level.WARNING, "Could not load persisted death locations", e);
        }
    }
}
