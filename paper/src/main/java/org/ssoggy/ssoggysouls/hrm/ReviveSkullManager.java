package org.ssoggy.ssoggysouls.hrm;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import org.ssoggy.ssoggysouls.SSoggySouls;
import org.ssoggy.ssoggysouls.model.PlayerData;
import org.ssoggy.ssoggysouls.util.MessageUtil;

// craftable revive skull thingy from HRM
public class ReviveSkullManager implements Listener {

    // Built lazily from the message key: static init order vs config loading is not guaranteed
    private static Component menuTitle() {
        return net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacyAmpersand()
                .deserialize(org.ssoggy.ssoggysouls.util.MessageUtil.getRaw("skull-menu-title"));
    }

    private final SSoggySouls plugin;
    private final NamespacedKey reviveSkullKey;

    public ReviveSkullManager(SSoggySouls plugin) {
        this.plugin = plugin;
        // use a stable namespace based on the plugin name to avoid legacy recipe keys because I feel like it
        String ns = plugin.getName().toLowerCase(Locale.ROOT);
        this.reviveSkullKey = new NamespacedKey(ns, "revive_skull");
    }

    public void registerRecipe() {
        ItemStack result = createReviveSkullItem();
        ShapedRecipe recipe = new ShapedRecipe(reviveSkullKey, result);
        recipe.shape("OGO", "TST", "OGO");
        recipe.setIngredient('O', Material.OBSIDIAN);
        recipe.setIngredient('G', Material.GHAST_TEAR);
        recipe.setIngredient('T', Material.TOTEM_OF_UNDYING);
        recipe.setIngredient('S', new RecipeChoice.MaterialChoice(
                Material.SKELETON_SKULL, Material.WITHER_SKELETON_SKULL,
                Material.ZOMBIE_HEAD, Material.CREEPER_HEAD,
                Material.PIGLIN_HEAD, Material.DRAGON_HEAD, Material.PLAYER_HEAD));

        // in case old recipe from a previous plugin exists, remove it
        try {
            NamespacedKey oldKey = new NamespacedKey("hardcorelimbo", "revive_skull");
            Bukkit.removeRecipe(oldKey);
        } catch (Exception ignored) {
            // legacy recipe may not exist so ignore any exception
        }

        Bukkit.addRecipe(recipe);
        plugin.debug("Registered Revive Skull crafting recipe.");
    }

    public void unregisterRecipe() {
        Bukkit.removeRecipe(reviveSkullKey);
    }

    public ItemStack createReviveSkullItem() {
        ItemStack item = new ItemStack(Material.PLAYER_HEAD);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacyAmpersand().deserialize(org.ssoggy.ssoggysouls.util.MessageUtil.getRaw("skull-item-name")));
            meta.lore(List.of(
                    net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacyAmpersand().deserialize(org.ssoggy.ssoggysouls.util.MessageUtil.getRaw("skull-item-lore-desc")),
                    Component.empty(),
                    net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacyAmpersand().deserialize(org.ssoggy.ssoggysouls.util.MessageUtil.getRaw("skull-item-lore-use"))));
            meta.getPersistentDataContainer().set(
                    reviveSkullKey, PersistentDataType.BYTE, (byte) 1);
            item.setItemMeta(meta);
        }
        return item;
    }

    public boolean isReviveSkull(ItemStack item) {
        if (item == null || item.getType() != Material.PLAYER_HEAD) return false;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return false;
        return meta.getPersistentDataContainer().has(reviveSkullKey, PersistentDataType.BYTE);
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        event.getPlayer().discoverRecipe(reviveSkullKey);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR
                && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;

        ItemStack item = event.getItem();
        if (!isReviveSkull(item)) return;

        event.setCancelled(true);
        Player player = event.getPlayer();

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            List<PlayerData> deadPlayers = plugin.getDatabaseManager().getDeadPlayers();

            if (deadPlayers.isEmpty()) {
                Bukkit.getScheduler().runTask(plugin, () ->
                        player.sendMessage(MessageUtil.get("skull-no-dead")));
                return;
            }

            Bukkit.getScheduler().runTask(plugin, () -> openMenu(player, deadPlayers));
        });
    }

    // package-private for tests
    void openMenu(Player player, List<PlayerData> deadPlayers) {
        // Round up to full rows so a multiple of 9 doesn't add a trailing empty row
        int slots = Math.max(9, Math.min(54, ((deadPlayers.size() + 8) / 9) * 9));
        Inventory inv = Bukkit.createInventory(null, slots, menuTitle());

        int maxItems = Math.min(deadPlayers.size(), slots);
        for (int i = 0; i < maxItems; i++) {
            PlayerData data = deadPlayers.get(i);
            inv.setItem(i, createMenuHead(data));
        }

        player.openInventory(inv);
        // String sound key: the Sound enum needs a live registry (breaks unit tests)
        player.playSound(player.getLocation(), "block.chest.open",
                org.bukkit.SoundCategory.PLAYERS, 0.7f, 1.3f);
    }

    private ItemStack createMenuHead(PlayerData data) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) head.getItemMeta();
        if (meta != null) {
            meta.setOwningPlayer(Bukkit.getOfflinePlayer(data.getUuid()));
            meta.displayName(Component.text(data.getUsername(), NamedTextColor.RED));
            List<Component> lore = new java.util.ArrayList<>(List.of(
                    net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacyAmpersand()
                            .deserialize(org.ssoggy.ssoggysouls.util.MessageUtil.getRaw("skull-menu-status"))));
            if (data.getLastDeath() > 0) {
                lore.add(net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacyAmpersand()
                        .deserialize(org.ssoggy.ssoggysouls.util.MessageUtil.getRaw("skull-menu-died",
                                "time", new java.text.SimpleDateFormat("MMM d, HH:mm").format(new java.util.Date(data.getLastDeath())))));
            }
            lore.add(Component.empty());
            lore.add(net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacyAmpersand()
                    .deserialize(org.ssoggy.ssoggysouls.util.MessageUtil.getRaw("skull-menu-click")));
            meta.lore(lore);
            head.setItemMeta(meta);
        }
        return head;
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!menuTitle().equals(event.getView().title())) return;
        event.setCancelled(true);

        if (event.getClickedInventory() == null) return;
        if (event.getClickedInventory() != event.getView().getTopInventory()) return;

        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType() != Material.PLAYER_HEAD) return;
        if (!(clicked.getItemMeta() instanceof SkullMeta skullMeta)) return;

        OfflinePlayer owner = skullMeta.getOwningPlayer();
        if (owner == null) return;

        Player player = (Player) event.getWhoClicked();
        UUID ownerUuid = owner.getUniqueId();

        // Re-check on the DB thread: the player may have been revived between opening
        // the menu and clicking, in which case handing out their head makes no sense.
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            boolean stillDead = plugin.getDatabaseManager().isPlayerDead(ownerUuid);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) return;
                if (!stillDead) {
                    player.sendMessage(MessageUtil.get("skull-already-revived",
                            "player", owner.getName() != null ? owner.getName() : "That player"));
                    player.closeInventory();
                    return;
                }
                giveHead(player, owner);
            });
        });
    }

    private static void giveHead(Player player, OfflinePlayer owner) {
        ItemStack headItem = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta headMeta = (SkullMeta) headItem.getItemMeta();
        if (headMeta != null) {
            headMeta.setOwningPlayer(owner);
            headMeta.displayName(net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacyAmpersand().deserialize(org.ssoggy.ssoggysouls.util.MessageUtil.getRaw("head-item-name", "player", owner.getName())));
            headMeta.lore(List.of(
                    net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacyAmpersand().deserialize(org.ssoggy.ssoggysouls.util.MessageUtil.getRaw("head-lore-fallen")),
                    net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacyAmpersand().deserialize(org.ssoggy.ssoggysouls.util.MessageUtil.getRaw("head-lore-place"))));
            headItem.setItemMeta(headMeta);
        }

        // Drop leftovers at the player's feet instead of deleting them when the inventory is full
        player.getInventory().addItem(headItem).values()
                .forEach(left -> player.getWorld().dropItem(player.getLocation(), left));
        player.closeInventory();
        player.sendMessage(MessageUtil.get("skull-received-head", "player", owner.getName()));
        player.playSound(player.getLocation(), org.bukkit.Sound.ENTITY_ITEM_PICKUP,
                org.bukkit.SoundCategory.PLAYERS, 0.6f, 1.4f);
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (menuTitle().equals(event.getView().title())) {
            event.setCancelled(true);
        }
    }

    public NamespacedKey getRecipeKey() {
        return reviveSkullKey;
    }
}
