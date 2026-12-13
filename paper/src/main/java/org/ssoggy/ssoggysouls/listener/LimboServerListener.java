package org.ssoggy.ssoggysouls.listener;

import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import org.ssoggy.ssoggysouls.SSoggySouls;
import org.ssoggy.ssoggysouls.util.MessageUtil;
import org.ssoggy.ssoggysouls.task.LimboCheckTask;

public class LimboServerListener implements Listener {

    private static final String PERM_BYPASS = "ssoggysouls.bypass";

    private final SSoggySouls plugin;
    private final LimboCheckTask checkTask;
    
    // Cache limbo spawn location to avoid repeated lookups
    private Location cachedLimboSpawn;

    // Extra Limbo commands allowed for dead players, from limbo.allowed-commands
    // (normalized to lowercase with a leading slash)
    private java.util.Set<String> cachedExtraAllowedCommands = java.util.Set.of();

    private static final java.util.Set<String> BUILTIN_WHITELISTED_COMMANDS = java.util.Set.of(
            "/msg", "/tell", "/r", "/reply", "/help", "/list",
            "/pstatus", "/psadmin", "/psa", "/revive", "/psetlives");

    // Players whose join DB check is still in flight: treated as dead until it resolves,
    // so the async window can't be used to run commands or take damage.
    private final java.util.Set<UUID> pendingJoinChecks = java.util.concurrent.ConcurrentHashMap.newKeySet();

    // Null-safe: ConcurrentHashMap throws NPE on a null key
    private boolean isPendingJoin(org.bukkit.entity.Player player) {
        UUID uuid = player.getUniqueId();
        return uuid != null && pendingJoinChecks.contains(uuid);
    }

    public LimboServerListener(SSoggySouls plugin, LimboCheckTask checkTask) {
        this.plugin = plugin;
        this.checkTask = checkTask;
        refreshLimboSpawnCache();
    }
    
    /**
     * Refreshes the cached limbo spawn location (call on config reload or spawn change).
     */
    public void refreshLimboSpawnCache() {
        this.cachedLimboSpawn = plugin.getLimboSpawn();
        java.util.Set<String> extras = new java.util.HashSet<>();
        org.bukkit.configuration.file.FileConfiguration cfg = plugin.getConfig();
        if (cfg != null) {
            for (String entry : cfg.getStringList("limbo.allowed-commands")) {
                if (entry == null) continue;
                String norm = entry.trim().toLowerCase(java.util.Locale.ROOT);
                if (norm.isEmpty()) continue;
                if (!norm.startsWith("/")) norm = "/" + norm;
                extras.add(norm);
            }
        }
        this.cachedExtraAllowedCommands = java.util.Set.copyOf(extras);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();

        if (player.hasPermission(PERM_BYPASS)) {
            if (plugin.isDebugMode()) {
                plugin.debug(player.getName() + " has bypass, skipping limbo lockdown.");
            }
            return;
        }

        pendingJoinChecks.add(player.getUniqueId());
        org.ssoggy.ssoggysouls.util.DbTasks.runDbLogged(plugin, "limbo join check", () -> {
            boolean isDead = plugin.getDatabaseManager().isPlayerDead(player.getUniqueId());

            Bukkit.getScheduler().runTask(plugin, () -> {
                pendingJoinChecks.remove(player.getUniqueId());
                if (!player.isOnline()) return;

                if (isDead) {
                    checkTask.addPlayer(player.getUniqueId());
                    applyLimboState(player);
                } else {
                    if (plugin.isDebugMode()) {
                        plugin.debug(player.getName() + " is alive, visiting Limbo.");
                    }
                    player.setGameMode(GameMode.SURVIVAL);
                    player.sendMessage(MessageUtil.get("limbo-visitor-welcome"));
                }
            });
        });
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        checkTask.removePlayer(event.getPlayer().getUniqueId());
        pendingJoinChecks.remove(event.getPlayer().getUniqueId());
    }

    /** Puts an online player into the dead Limbo state (e.g. after an admin kill on Limbo). */
    public void markDead(Player player) {
        checkTask.addPlayer(player.getUniqueId());
        applyLimboState(player);
    }

    private void applyLimboState(Player player) {
        player.setGameMode(GameMode.ADVENTURE);

        player.getInventory().clear();
        player.getInventory().setArmorContents(null);

        player.setExp(0);
        player.setLevel(0);

        AttributeInstance maxHealthAttr = player.getAttribute(Attribute.MAX_HEALTH);
        double maxHealth = maxHealthAttr != null ? maxHealthAttr.getBaseValue() : 20.0;
        player.setHealth(maxHealth);
        player.setFoodLevel(20);
        player.setSaturation(20f);

        Location spawn = cachedLimboSpawn; // Use cached value
        if (spawn != null && spawn.getWorld() != null) {
            player.teleport(findSafeLocation(spawn));
        } else {
            player.teleport(player.getWorld().getSpawnLocation());
            plugin.getLogger().warning("Limbo spawn not set! Using world spawn. "
                    + "Use /setlimbospawn to configure.");
        }

        player.sendMessage(MessageUtil.getNoPrefix("limbo-welcome"));
        
        if (plugin.isDebugMode()) {
            plugin.debug("Applied limbo state to " + player.getName());
        }
    }

    private static Location findSafeLocation(Location loc) {
        Location safe = loc.clone();
        org.bukkit.World world = safe.getWorld();
        if (world == null) return safe;

        int maxY = world.getMaxHeight();
        int safeBlockX = safe.getBlockX();
        int safeBlockZ = safe.getBlockZ();
        int startY = safe.getBlockY();

        for (int blockY = startY; blockY < maxY - 1; blockY++) {
            if (world.getBlockAt(safeBlockX, blockY, safeBlockZ).getType().isAir()
                    && world.getBlockAt(safeBlockX, blockY + 1, safeBlockZ).getType().isAir()) {
                safe.setY(blockY);
                return safe;
            }
        }
        // Fallback: use original + 2 to be above the block
        safe.setY(startY + 2.0);
        return safe;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onCommandPreprocess(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (player.hasPermission(PERM_BYPASS) || player.hasPermission("ssoggysouls.admin")) return;

        String rawMessage = event.getMessage();
        int spaceIdx = rawMessage.indexOf(' ');
        String command = (spaceIdx == -1 ? rawMessage : rawMessage.substring(0, spaceIdx)).toLowerCase(java.util.Locale.ROOT);

        if (isWhitelistedCommand(command)) {
            return;
        }

        // Synchronously check gameMode to prevent command execution for dead limbo players without delay or performCommand injection.
        // Players whose join check is still pending count as dead too, closing the async window.
        boolean likelyLimboDead = player.getGameMode() == GameMode.ADVENTURE || isPendingJoin(player);
        if (likelyLimboDead) {
            event.setCancelled(true);
            player.sendMessage(MessageUtil.get("limbo-cannot-leave"));
        }
    }

    private boolean isWhitelistedCommand(String command) {
        return BUILTIN_WHITELISTED_COMMANDS.contains(command)
                || cachedExtraAllowedCommands.contains(command);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onEntityDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;

        Location limboSpawn = cachedLimboSpawn;
        if (limboSpawn != null
                && limboSpawn.getWorld() != null
                && player.getWorld().equals(limboSpawn.getWorld())
                && (player.getGameMode() == GameMode.ADVENTURE || isPendingJoin(player))) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPortal(PlayerPortalEvent event) {
        Player player = event.getPlayer();
        if (player.hasPermission(PERM_BYPASS)) {
            return;
        }
        boolean likelyLimboDead = player.getGameMode() == GameMode.ADVENTURE || isPendingJoin(player);
        if (likelyLimboDead) {
            event.setCancelled(true);
        }

        Location from = event.getFrom().clone();
        Location to = event.getTo() != null ? event.getTo().clone() : null;
        UUID uuid = player.getUniqueId();

        org.ssoggy.ssoggysouls.util.DbTasks.runDbLogged(plugin, "limbo move check", () -> {
            boolean dead = plugin.getDatabaseManager().isPlayerDead(uuid);

            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) return;
                if (!dead) {
                    if (likelyLimboDead && to != null) {
                        player.teleport(to);
                    }
                    return;
                }
                player.teleport(from);
                player.sendMessage(MessageUtil.get("limbo-cannot-leave"));
            });
        });
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();

        Location to = event.getTo();
        if (to == null) {
            return;
        }

        int minHeight = (to.getWorld() != null ? to.getWorld() : player.getWorld()).getMinHeight();
        if (to.getY() < minHeight) {
            Location spawn = cachedLimboSpawn; // Use cached value
            if (spawn != null && spawn.getWorld() != null) {
                player.teleport(spawn);
            } else {
                player.teleport(player.getWorld().getSpawnLocation());
            }
        }
    }
}
