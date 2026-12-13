package org.ssoggy.ssoggysouls.hrm;

import java.util.UUID;
import java.util.logging.Level;

import org.bukkit.Bukkit;
import org.bukkit.EntityEffect;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import org.ssoggy.ssoggysouls.SSoggySouls;
import org.ssoggy.ssoggysouls.database.DatabaseManager;
import org.ssoggy.ssoggysouls.util.MessageUtil;

// Detects when a player head is placed for the HRM structure.
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class RevivalStructureListener implements Listener {

    private final SSoggySouls plugin;
    private final DatabaseManager db;
    private static final Map<UUID, Location> PENDING_REVIVALS = new ConcurrentHashMap<>();

    public static Location consumePendingRevival(UUID uuid) {
        return PENDING_REVIVALS.remove(uuid);
    }

    public RevivalStructureListener(SSoggySouls plugin) {
        this.plugin = plugin;
        this.db = plugin.getDatabaseManager();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (!plugin.isHrmStructureRevive()) return;

        Block placed = event.getBlockPlaced();
        Material type = placed.getType();
        if (type != Material.PLAYER_HEAD && type != Material.PLAYER_WALL_HEAD) return;

        // get owner of placed head
        ItemStack item = event.getItemInHand();
        if (!(item.getItemMeta() instanceof SkullMeta skullMeta)) return;

        OfflinePlayer skullOwner = skullMeta.getOwningPlayer();
        if (skullOwner == null) return;

        UUID ownerUuid = skullOwner.getUniqueId();
        Player placer = event.getPlayer();

        // check if structure is correct because idk it feels pretty essential
        if (!isRitualStructure(placed)) {
            checkIncompleteStructure(placed, placer);
            return;
        }

        // db checkkkkk
        org.ssoggy.ssoggysouls.util.DbTasks.runDbLogged(plugin, "ritual revive check", () -> {
            boolean isDead = db.isPlayerDead(ownerUuid);

            if (!isDead) {
                String name = skullOwner.getName() != null ? skullOwner.getName() : "Player";
                sendError(placer, MessageUtil.get("revive-not-dead", "player", name));
                Bukkit.getScheduler().runTask(plugin, () -> playErrorEffect(placed));
                return;
            }

            boolean success = db.revivePlayer(ownerUuid, plugin.getLivesOnRevive());
            if (!success) {
                sendError(placer, MessageUtil.get("command-error-database"));
                return;
            }
            org.ssoggy.ssoggysouls.util.TabFooterUtil.refresh(plugin, ownerUuid);

            String name = skullOwner.getName() != null ? skullOwner.getName() : "Player";
            // (name is also interpolated into player-facing messages below; escaped at send time)
            plugin.getLogger().log(Level.INFO,
                    "{0} revived {1} via ritual structure!",
                    new Object[]{placer.getName(), name});

            // visual effects on main thread
            Bukkit.getScheduler().runTask(plugin, () ->
                    performRevival(placed, placer, ownerUuid, name));
        });
    }

    private void performRevival(Block headBlock, Player summoner, UUID revivedUuid, String revivedName) {
        Location spawnLoc = headBlock.getLocation().add(0.5, 0.05, 0.5);
        World world = headBlock.getWorld();

        breakStructure(headBlock);

        if (Boolean.TRUE.equals(org.ssoggy.ssoggysouls.hrm.dlc.util.RPStatic.CONFIG_RULES
                .getOrDefault("ritual-lightning-strike", true))) {
            world.strikeLightningEffect(spawnLoc);
        }

        summoner.sendMessage(MessageUtil.get("revive-admin-success",
                "player", revivedName, "lives", plugin.getLivesOnRevive()));

        Player revived = Bukkit.getPlayer(revivedUuid);
        if (revived != null && revived.isOnline()) {
            restoreAtStructure(plugin, revived, spawnLoc);
        } else {
            PENDING_REVIVALS.put(revivedUuid, spawnLoc);
            summoner.sendMessage(MessageUtil.get("revive-from-limbo",
                    "player", revivedName));
        }
    }

    public static void restoreAtStructure(SSoggySouls plugin, Player revived, Location spawnLoc) {
        // Match the loaders and the other revive paths: ritual revives also grant the
        // post-revive protection cooldown so the restored life isn't lost to an instant re-death.
        plugin.getMainServerListener().grantReviveCooldown(revived.getUniqueId());
        revived.teleport(spawnLoc);
        revived.setGameMode(GameMode.SURVIVAL);
        revived.sendMessage(MessageUtil.get("revive-success"));
        org.ssoggy.ssoggysouls.util.TitleUtil.show(revived, "title-revived");
        org.ssoggy.ssoggysouls.util.SoundFxUtil.playRevive(revived);

        // effects after revive since HRM does it too and i have it built in so
        revived.getActivePotionEffects().forEach(e ->
                revived.removePotionEffect(e.getType()));

        // durations come from the configurable hrm timers (defaults: 100 ticks = 5s)
        int resistanceTicks = org.ssoggy.ssoggysouls.hrm.dlc.util.RPStatic.CONFIG_TIMERS
                .getOrDefault("revive-resistance-ticks", 100);
        int glowingTicks = org.ssoggy.ssoggysouls.hrm.dlc.util.RPStatic.CONFIG_TIMERS
                .getOrDefault("revive-glowing-ticks", 100);
        if (resistanceTicks > 0) {
            revived.addPotionEffect(new PotionEffect(
                    PotionEffectType.RESISTANCE, resistanceTicks, 4, false, true));
        }
        if (glowingTicks > 0) {
            revived.addPotionEffect(new PotionEffect(
                    PotionEffectType.GLOWING, glowingTicks, 0, false, true));
        }

        // attempt to do totem of undying animation (will prob only work if you are revived within the spectator time window but hey its worth a shot and its cool for that window anyway)
        if (Boolean.TRUE.equals(org.ssoggy.ssoggysouls.hrm.dlc.util.RPStatic.CONFIG_RULES
                .getOrDefault("ritual-totem-effect", true))) {
            revived.playEffect(EntityEffect.TOTEM_RESURRECT);
        }
    }

    // package-private for tests
    boolean isRitualStructure(Block headBlock) {
        int hx = headBlock.getX();
        int hy = headBlock.getY();
        int hz = headBlock.getZ();
        World world = headBlock.getWorld();

        // fence below da head
        if (!isInTagList(world, hx, hy - 1, hz, "fence-blocktag")) return false;

        // ore block below the fence
        if (!isInTagList(world, hx, hy - 2, hz, "ore-blocktag")) return false;

        int by = hy - 2;

        // soul sand corners
        if (!isInTagList(world, hx - 1, by, hz - 1, "soul-sand-blocktag")) return false;
        if (!isInTagList(world, hx + 1, by, hz - 1, "soul-sand-blocktag")) return false;
        if (!isInTagList(world, hx - 1, by, hz + 1, "soul-sand-blocktag")) return false;
        if (!isInTagList(world, hx + 1, by, hz + 1, "soul-sand-blocktag")) return false;

        // stair edges
        if (!isInTagList(world, hx, by, hz - 1, "stair-blocktag")) return false;
        if (!isInTagList(world, hx - 1, by, hz, "stair-blocktag")) return false;
        if (!isInTagList(world, hx + 1, by, hz, "stair-blocktag")) return false;
        if (!isInTagList(world, hx, by, hz + 1, "stair-blocktag")) return false;

        // flowers on the corners above the soul sand
        int my = hy - 1;
        if (!isInTagList(world, hx - 1, my, hz - 1, "flower-blocktag")) return false;
        if (!isInTagList(world, hx + 1, my, hz - 1, "flower-blocktag")) return false;
        if (!isInTagList(world, hx - 1, my, hz + 1, "flower-blocktag")) return false;
        return isInTagList(world, hx + 1, my, hz + 1, "flower-blocktag");
    }

    // The structure materials come from the configurable hrm.* blocktag lists
    // (config.yml or /revivalconfig structure), shared with the loader builds.
    private static boolean isInTagList(World world, int x, int y, int z, String tagKey) {
        Material type = world.getBlockAt(x, y, z).getType();
        return org.ssoggy.ssoggysouls.hrm.dlc.util.RPStatic.BLOCK_TAGS
                .getOrDefault(tagKey, java.util.Set.of())
                .contains(type);
    }

    private void breakStructure(Block headBlock) {
        int hx = headBlock.getX();
        int hy = headBlock.getY();
        int hz = headBlock.getZ();
        World world = headBlock.getWorld();
        boolean leaveBase = plugin.isHrmLeaveStructureBase();

        // head
        setAir(world, hx, hy, hz);

        // fence + 4 roses
        setAir(world, hx, hy - 1, hz);
        setAir(world, hx - 1, hy - 1, hz - 1);
        setAir(world, hx + 1, hy - 1, hz - 1);
        setAir(world, hx - 1, hy - 1, hz + 1);
        setAir(world, hx + 1, hy - 1, hz + 1);

        if (!leaveBase) {
            int by = hy - 2;
            setAir(world, hx, by, hz);
            setAir(world, hx - 1, by, hz - 1);
            setAir(world, hx + 1, by, hz - 1);
            setAir(world, hx - 1, by, hz + 1);
            setAir(world, hx + 1, by, hz + 1);
            setAir(world, hx, by, hz - 1);
            setAir(world, hx - 1, by, hz);
            setAir(world, hx + 1, by, hz);
            setAir(world, hx, by, hz + 1);
        }
    }

    private static void setAir(World world, int x, int y, int z) {
        world.getBlockAt(x, y, z).setType(Material.AIR);
    }

    private void checkIncompleteStructure(Block headBlock, Player placer) {
        World world = headBlock.getWorld();
        int hx = headBlock.getX();
        int hy = headBlock.getY();
        int hz = headBlock.getZ();

        Block fence = world.getBlockAt(hx, hy - 1, hz);
        Block ore = world.getBlockAt(hx, hy - 2, hz);

        // Partial match: fence and ore are present, but the rest of the structure is incomplete.
        if (isInTagList(world, hx, hy - 1, hz, "fence-blocktag")
                && isInTagList(world, hx, hy - 2, hz, "ore-blocktag")) {
            placer.sendMessage(MessageUtil.get("revival-structure-incomplete"));
            java.util.List<String> missing = missingStructureParts(headBlock);
            if (!missing.isEmpty()) {
                placer.sendMessage(MessageUtil.get("revival-structure-missing",
                        "parts", String.join("&7, &e", missing)));
            }
            playErrorEffect(headBlock);
        }
    }

    /** Human-readable names of the ritual parts that are missing at the given head block. */
    java.util.List<String> missingStructureParts(Block headBlock) {
        int hx = headBlock.getX();
        int hy = headBlock.getY();
        int hz = headBlock.getZ();
        World world = headBlock.getWorld();
        java.util.List<String> missing = new java.util.ArrayList<>();

        if (!isInTagList(world, hx, hy - 1, hz, "fence-blocktag")) missing.add("fence under the head");
        if (!isInTagList(world, hx, hy - 2, hz, "ore-blocktag")) missing.add("ore block under the fence");

        int by = hy - 2;
        if (!isInTagList(world, hx - 1, by, hz - 1, "soul-sand-blocktag")
                || !isInTagList(world, hx + 1, by, hz - 1, "soul-sand-blocktag")
                || !isInTagList(world, hx - 1, by, hz + 1, "soul-sand-blocktag")
                || !isInTagList(world, hx + 1, by, hz + 1, "soul-sand-blocktag")) {
            missing.add("soul sand corners");
        }
        if (!isInTagList(world, hx, by, hz - 1, "stair-blocktag")
                || !isInTagList(world, hx - 1, by, hz, "stair-blocktag")
                || !isInTagList(world, hx + 1, by, hz, "stair-blocktag")
                || !isInTagList(world, hx, by, hz + 1, "stair-blocktag")) {
            missing.add("stair edges");
        }

        int my = hy - 1;
        if (!isInTagList(world, hx - 1, my, hz - 1, "flower-blocktag")
                || !isInTagList(world, hx + 1, my, hz - 1, "flower-blocktag")
                || !isInTagList(world, hx - 1, my, hz + 1, "flower-blocktag")
                || !isInTagList(world, hx + 1, my, hz + 1, "flower-blocktag")) {
            missing.add("flowers on the corners");
        }
        return missing;
    }

    private static void sendError(Player player, String colorizedMessage) {
        Bukkit.getScheduler().runTask(SSoggySouls.getInstance(), () ->
                player.sendMessage(colorizedMessage));
    }

    private static void playErrorEffect(Block block) {
        block.getWorld().playSound(block.getLocation(),
                Sound.BLOCK_FIRE_EXTINGUISH, SoundCategory.BLOCKS, 0.4f, 20f);
    }
}
