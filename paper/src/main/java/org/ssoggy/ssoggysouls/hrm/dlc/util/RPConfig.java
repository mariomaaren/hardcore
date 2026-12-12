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

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.configuration.file.FileConfiguration;

public class RPConfig {
    private RPConfig() {}

    private static final Set<Material> DEFAULT_FENCES = Set.of(
            Material.OAK_FENCE, Material.SPRUCE_FENCE, Material.BIRCH_FENCE,
            Material.JUNGLE_FENCE, Material.ACACIA_FENCE, Material.DARK_OAK_FENCE,
            Material.MANGROVE_FENCE, Material.CHERRY_FENCE, Material.BAMBOO_FENCE,
            Material.CRIMSON_FENCE, Material.WARPED_FENCE, Material.NETHER_BRICK_FENCE
    );

    private static Set<Material> getFenceBlockTagValues() {
        try {
            if (org.bukkit.Bukkit.getServer() != null && Tag.FENCES != null) {
                Set<Material> values = Tag.FENCES.getValues();
                if (values != null && !values.isEmpty()) {
                    return values;
                }
            }
        } catch (Throwable ignored) {
            // Unbootstrapped Bukkit runtime in unit tests
        }
        return DEFAULT_FENCES;
    }

    private static final Set<Material> DEFAULT_STAIRS = Set.of(
            Material.OAK_STAIRS, Material.SPRUCE_STAIRS, Material.BIRCH_STAIRS,
            Material.JUNGLE_STAIRS, Material.ACACIA_STAIRS, Material.DARK_OAK_STAIRS,
            Material.MANGROVE_STAIRS, Material.CHERRY_STAIRS, Material.BAMBOO_STAIRS,
            Material.CRIMSON_STAIRS, Material.WARPED_STAIRS, Material.STONE_STAIRS,
            Material.COBBLESTONE_STAIRS, Material.BRICK_STAIRS, Material.NETHER_BRICK_STAIRS,
            Material.QUARTZ_STAIRS, Material.SANDSTONE_STAIRS, Material.RED_SANDSTONE_STAIRS,
            Material.PRISMARINE_STAIRS, Material.PURPUR_STAIRS, Material.COBBLED_DEEPSLATE_STAIRS,
            Material.POLISHED_BLACKSTONE_STAIRS, Material.END_STONE_BRICK_STAIRS,
            Material.RED_NETHER_BRICK_STAIRS, Material.BLACKSTONE_STAIRS,
            Material.POLISHED_DEEPSLATE_STAIRS,
            Material.CUT_COPPER_STAIRS, Material.WAXED_CUT_COPPER_STAIRS
    );

    private static Set<Material> getStairBlockTagValues() {
        try {
            if (org.bukkit.Bukkit.getServer() != null && Tag.STAIRS != null) {
                Set<Material> values = Tag.STAIRS.getValues();
                if (values != null && !values.isEmpty()) {
                    return values;
                }
            }
        } catch (Throwable ignored) {
            // Unbootstrapped Bukkit runtime in unit tests
        }
        return DEFAULT_STAIRS;
    }

    // Defaults match the classic HRM ritual structure documented in the README:
    // soul sand corners, wither roses, a beacon-base block in the middle, any fence,
    // and any stairs on the edges. All of these are configurable via the hrm.* blocktag
    // lists in config.yml (or in-game with /revivalconfig structure).
    private static final HashMap<String, Set<Material>> defaultBlockTag = new HashMap<>(Map.ofEntries(
            Map.entry("soul-sand-blocktag", Set.of(Material.SOUL_SAND, Material.SOUL_SOIL)),
            Map.entry("flower-blocktag", Set.of(Material.WITHER_ROSE)),
            Map.entry("ore-blocktag", Set.of(Material.BEACON, Material.GOLD_BLOCK, Material.IRON_BLOCK,
                    Material.DIAMOND_BLOCK, Material.EMERALD_BLOCK, Material.NETHERITE_BLOCK)),
            Map.entry("fence-blocktag", getFenceBlockTagValues()),
            Map.entry("stair-blocktag", getStairBlockTagValues()))
    );
    private static final HashMap<String, Boolean> defaultConfigRules = new HashMap<>(Map.ofEntries(
            Map.entry("lose-inventory", false),
            Map.entry("restrict-menu-access", true),
            Map.entry("creative-players-drop-heads", false),
            Map.entry("keep-structure-base", true),
            Map.entry("head-effects", true),
            Map.entry("head-burns-in-lava", false), // Places playerhead when false
            Map.entry("ritual-lightning-strike", true), // Strike lightning on revival
            Map.entry("ritual-totem-effect", true), // Show totem animation on revival
            Map.entry("ghost-mode-particles", false)) // Show particles at death location for ghosts
    );
    private static final HashMap<String, Integer> defaultConfigTimers = new HashMap<>(Map.ofEntries(
            Map.entry("trusted-obituary-after", 60), // 1m
            Map.entry("friends-obituary-after", 600), // 10m
            Map.entry("public-obituary-after", 3600), // 60m
            Map.entry("spectator-headrestrict-radius", 16), // 16blocks
            Map.entry("revive-resistance-ticks", 100), // 5 seconds
            Map.entry("revive-glowing-ticks", 100)) // 5 seconds
    );

    static {
        @SuppressWarnings("unchecked")
        Map<String, Set<Material>> clonedTags = (Map<String, Set<Material>>) defaultBlockTag.clone();
        @SuppressWarnings("unchecked")
        Map<String, Boolean> clonedRules = (Map<String, Boolean>) defaultConfigRules.clone();
        @SuppressWarnings("unchecked")
        Map<String, Integer> clonedTimers = (Map<String, Integer>) defaultConfigTimers.clone();
        RPStatic.BLOCK_TAGS = clonedTags;
        RPStatic.CONFIG_RULES = clonedRules;
        RPStatic.CONFIG_TIMERS = clonedTimers;
    }

    public static void init() {
        RPStatic.CLIENT.saveDefaultConfig();
        RPStatic.CLIENT.reloadConfig();
        FileConfiguration fileConfiguration = RPStatic.CLIENT.getConfig();
        RPStatic.BLOCK_TAGS.replaceAll((key, value) -> {
            String hrmPath = "hrm." + key;
            if (fileConfiguration.contains(hrmPath)) {
                return parseMaterials(fileConfiguration.getStringList(hrmPath));
            }
            if (fileConfiguration.contains(key)) {
                return parseMaterials(fileConfiguration.getStringList(key));
            }
            return value;
        });
        RPStatic.CONFIG_RULES.replaceAll((key, value) -> fileConfiguration.contains("hrm." + key)
                ? fileConfiguration.getBoolean("hrm." + key, value)
                : fileConfiguration.getBoolean(key, value));
        RPStatic.CONFIG_TIMERS.replaceAll((key, value) -> fileConfiguration.contains("hrm." + key)
                ? fileConfiguration.getInt("hrm." + key, value)
                : fileConfiguration.getInt(key, value));
    }

    public static byte resetBlockTag(String where) {
        return defaultBlockTag.containsKey(where) ? setBlockTag(where, defaultBlockTag.get(where)) : 0;
    }

    public static byte setBlockTag(String where, Set<Material> who) {
        try {
            JavaPlugin instance = RPStatic.CLIENT;
            instance.getConfig().set("hrm." + where, who.stream().map(Enum::name).toList());
            instance.saveConfig();
            RPStatic.BLOCK_TAGS.put(where, who);
            return 1;
        } catch (Exception e) {
            RPStatic.LOGGER.log(java.util.logging.Level.SEVERE, "Configuration error", e);
            return 0;
        }
    }

    public static byte setConfigRule(String where, boolean who) {
        try {
            JavaPlugin instance = RPStatic.CLIENT;
            instance.getConfig().set("hrm." + where, who);
            instance.saveConfig();
            RPStatic.CONFIG_RULES.put(where, who);
            return 1;
        } catch (Exception e) {
            RPStatic.LOGGER.log(java.util.logging.Level.SEVERE, "Configuration error", e);
            return 0;
        }
    }

    public static byte setConfigTimer(String where, int who) {
        try {
            JavaPlugin instance = RPStatic.CLIENT;
            instance.getConfig().set("hrm." + where, who);
            instance.saveConfig();
            RPStatic.CONFIG_TIMERS.put(where, who);
            return 1;
        } catch (Exception e) {
            RPStatic.LOGGER.log(java.util.logging.Level.SEVERE, "Configuration error", e);
            return 0;
        }
    }

    private static Set<Material> parseMaterials(List<String> values) {
        return values.stream().map(Material::matchMaterial).filter(Objects::nonNull).collect(Collectors.toSet());
    }
}
