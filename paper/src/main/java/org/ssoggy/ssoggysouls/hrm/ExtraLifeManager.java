package org.ssoggy.ssoggysouls.hrm;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import net.kyori.adventure.text.Component;

import org.ssoggy.ssoggysouls.SSoggySouls;
import org.ssoggy.ssoggysouls.database.DatabaseManager;
import org.ssoggy.ssoggysouls.model.PlayerData;
import org.ssoggy.ssoggysouls.util.MessageUtil;

public class ExtraLifeManager implements Listener {

    private static final String PDC_KEY_VALUE = "extra_life";

    private final SSoggySouls plugin;
    private final DatabaseManager db;
    private final NamespacedKey extraLifeKey;
    private final NamespacedKey recipeKey;
    // Players with an Extra Life use still being processed; blocks right-click spam dupes
    private final Set<UUID> inFlight = ConcurrentHashMap.newKeySet();

    public ExtraLifeManager(SSoggySouls plugin) {
        this.plugin = plugin;
        this.db = plugin.getDatabaseManager();
        String ns = plugin.getName().toLowerCase(java.util.Locale.ROOT);
        this.extraLifeKey = new NamespacedKey(ns, PDC_KEY_VALUE);
        this.recipeKey = new NamespacedKey(ns, "extra_life_recipe");
    }

    public void registerRecipe() {
        ItemStack result = createExtraLifeItem();

        // check recipe shape and ingredients from config
        var cfg = plugin.getConfig();
        String row1 = cfg.getString("extra-life.recipe.row1", "GEG");
        String row2 = cfg.getString("extra-life.recipe.row2", "ENE");
        String row3 = cfg.getString("extra-life.recipe.row3", "GEG");

        // A malformed shape (wrong row count/length) would make ShapedRecipe.shape() throw
        // and break plugin enable — fall back to the default shape instead.
        if (!isValidShape(row1, row2, row3)) {
            plugin.getLogger().log(Level.WARNING,
                    "Invalid extra-life recipe shape ({0} / {1} / {2}); using default GEG/ENE/GEG.",
                    new Object[]{row1, row2, row3});
            row1 = "GEG";
            row2 = "ENE";
            row3 = "GEG";
        }

        ShapedRecipe recipe = new ShapedRecipe(recipeKey, result);
        recipe.shape(row1, row2, row3);

        var ingredientSection = cfg.getConfigurationSection("extra-life.recipe.ingredients");
        Map<Character, Material> ingredients = new HashMap<>();
        if (ingredientSection != null) {
            for (String key : ingredientSection.getKeys(false)) {
                String materialName = ingredientSection.getString(key, "STONE");
                Material mat = (materialName != null) ? Material.matchMaterial(materialName) : null;
                if (mat != null && key.length() == 1) {
                    ingredients.put(key.charAt(0), mat);
                } else {
                    plugin.getLogger().log(Level.WARNING,
                            "Invalid extra-life recipe ingredient: {0}={1}",
                            new Object[]{key, materialName});
                }
            }
        } else {
            ingredients.put('G', Material.GOLD_BLOCK);
            ingredients.put('E', Material.EMERALD);
            ingredients.put('N', Material.NETHER_STAR);
        }

        // Every character used in the shape must have an ingredient, otherwise crafting
        // the recipe can fail at runtime. Warn loudly and fill gaps with STONE so the
        // recipe at least stays functional.
        Set<Character> shapeChars = new HashSet<>();
        for (String row : new String[]{row1, row2, row3}) {
            for (char c : row.toCharArray()) {
                if (c != ' ') shapeChars.add(c);
            }
        }
        for (char c : shapeChars) {
            Material mat = ingredients.get(c);
            if (mat == null) {
                plugin.getLogger().log(Level.WARNING,
                        "Extra-life recipe uses ''{0}'' in the pattern but has no ingredient for it; using STONE.",
                        c);
                mat = Material.STONE;
            }
            recipe.setIngredient(c, mat);
        }

        Bukkit.addRecipe(recipe);
        plugin.debug("Registered Extra Life crafting recipe.");
    }

    private static boolean isValidShape(String row1, String row2, String row3) {
        return row1 != null && row2 != null && row3 != null
                && row1.length() >= 1 && row1.length() <= 3
                && row2.length() >= 1 && row2.length() <= 3
                && row3.length() >= 1 && row3.length() <= 3
                && row1.length() == row2.length() && row2.length() == row3.length();
    }

    public void unregisterRecipe() {
        Bukkit.removeRecipe(recipeKey);
    }

    public ItemStack createExtraLifeItem() {
        String matName = plugin.getConfig().getString("extra-life.item-material", "NETHER_STAR");
        Material itemMaterial = (matName != null) ? Material.matchMaterial(matName) : null;
        if (itemMaterial == null) {
            plugin.getLogger().warning("extra-life.item-material '" + matName
                    + "' is not a valid material; falling back to NETHER_STAR");
            itemMaterial = Material.NETHER_STAR;
        }

        ItemStack item = new ItemStack(itemMaterial);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacyAmpersand().deserialize(org.ssoggy.ssoggysouls.util.MessageUtil.getRaw("extralife-name")));
            meta.lore(List.of(
                    net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacyAmpersand().deserialize(org.ssoggy.ssoggysouls.util.MessageUtil.getRaw("extralife-lore-use")),
                    net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacyAmpersand().deserialize(org.ssoggy.ssoggysouls.util.MessageUtil.getRaw("extralife-lore-consumed"))));
            meta.getPersistentDataContainer().set(extraLifeKey, PersistentDataType.BYTE, (byte) 1);
            item.setItemMeta(meta);
        }
        return item;
    }

    private boolean isExtraLifeItem(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        ItemMeta meta = item.getItemMeta();
        return meta != null
                && meta.getPersistentDataContainer().has(extraLifeKey, PersistentDataType.BYTE);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR
                && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;

        ItemStack item = event.getItem();
        if (!isExtraLifeItem(item)) return;

        event.setCancelled(true);
        Player player = event.getPlayer();
        if (!inFlight.add(player.getUniqueId())) return;

        // Take one item up front (main thread) so the same stack can never pay for
        // more than one life; it is refunded if the use is rejected.
        ItemStack single = item.clone();
        single.setAmount(1);
        item.setAmount(item.getAmount() - 1);

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            boolean consumed = false;
            try {
                consumed = consumeExtraLife(player);
            } finally {
                final boolean used = consumed;
                Bukkit.getScheduler().runTask(plugin, () -> {
                    inFlight.remove(player.getUniqueId());
                    if (!used && player.isOnline()) {
                        player.getInventory().addItem(single).values()
                                .forEach(left -> player.getWorld().dropItem(player.getLocation(), left));
                    }
                });
            }
        });
    }

    private boolean consumeExtraLife(Player player) {
        PlayerData data;
        try {
            data = db.getPlayerStrict(player.getUniqueId());
        } catch (java.sql.SQLException e) {
            // Don't create a record over the real one on a failed read; the item is refunded
            plugin.getLogger().log(Level.WARNING, e, () -> "Could not load " + player.getName() + " for Extra Life");
            return false;
        }
        if (data == null) {
            data = PlayerData.createNew(player.getUniqueId(), player.getName(),
                    plugin.getDefaultLives(), plugin.getGracePeriodMillis());
            db.savePlayer(data);
        }

        if (data.isDead()) {
            Bukkit.getScheduler().runTask(plugin, () ->
                    player.sendMessage(MessageUtil.get("extra-life-dead")));
            return false;
        }

        int maxLives = plugin.getMaxLives();
        // Atomic conditional increment so concurrent writers can't lose this life
        if (!db.incrementLives(data.getUuid(), maxLives)) {
            PlayerData latest = db.getPlayer(data.getUuid());
            boolean nowDead = latest != null && latest.isDead();
            Bukkit.getScheduler().runTask(plugin, () -> player.sendMessage(nowDead
                    ? MessageUtil.get("extra-life-dead")
                    : MessageUtil.get("extra-life-max", "max", maxLives)));
            return false;
        }

        PlayerData updated = db.getPlayer(data.getUuid());
        int newLives = updated != null ? updated.getLives() : data.getLives() + 1;
        plugin.getLogger().log(Level.INFO, "{0} used Extra Life item (now {1} lives)",
                new Object[]{player.getName(), newLives});

        final int finalLives = newLives;
        org.ssoggy.ssoggysouls.util.TabFooterUtil.refresh(plugin, player.getUniqueId());
        Bukkit.getScheduler().runTask(plugin, () -> {
            player.sendMessage(MessageUtil.get("extra-life-used",
                    "lives", finalLives));

            Location loc = player.getLocation();
            if (loc != null) {
                player.playSound(loc, Sound.ENTITY_PLAYER_LEVELUP,
                        SoundCategory.PLAYERS, 1.0f, 1.2f);
            }
            player.addPotionEffect(new PotionEffect(
                    PotionEffectType.GLOWING, 60, 0, false, true));
        });
        return true;
    }
}
