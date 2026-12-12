package org.ssoggy.ssoggysouls.hrm;

import com.mojang.authlib.GameProfile;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ResolvableProfile;
import org.ssoggy.ssoggysouls.database.DatabaseManager;
import org.ssoggy.ssoggysouls.model.PlayerData;
import org.ssoggy.ssoggysouls.util.MessageUtil;

import java.util.List;
import java.util.concurrent.CompletableFuture;

public class ReviveSkullManager {

    private ReviveSkullManager() {}

    public static void register(DatabaseManager db) {
        UseItemCallback.EVENT.register((player, world, hand) -> {
            if (world.isClientSide() || !(player instanceof ServerPlayer serverPlayer)) {
                return InteractionResult.PASS;
            }

            ItemStack stack = player.getItemInHand(hand);
            if (!isReviveSkull(stack)) {
                return InteractionResult.PASS;
            }

            CompletableFuture.runAsync(() -> {
                PlayerData data = db.getPlayer(serverPlayer.getUUID());
                if (!canUseReviveFeatures(serverPlayer, data)) {
                    refreshPlayerDataAsync(serverPlayer, db);
                    return;
                }

                List<PlayerData> deadPlayers = db.getDeadPlayers();
                serverPlayer.level().getServer().execute(() -> openMenu(serverPlayer, deadPlayers, db));
            });

            return InteractionResult.CONSUME; // Prevent placing
        });
    }

    private static void openMenu(ServerPlayer player, List<PlayerData> deadPlayers, DatabaseManager db) {
        if (deadPlayers == null || deadPlayers.isEmpty()) {
            player.sendSystemMessage(MessageUtil.get("skull-no-dead"));
            return;
        }

        int rows = Math.min(6, ((deadPlayers.size() - 1) / 9) + 1);
        int numSlots = rows * 9;

        SimpleContainer container = new SimpleContainer(numSlots);
        for (int i = 0; i < numSlots; i++) {
            container.setItem(i, i < deadPlayers.size() ? createMenuHead(deadPlayers.get(i)) : ItemStack.EMPTY);
        }

        MenuType<ChestMenu> menuType = getMenuType(rows);

        player.openMenu(new SimpleMenuProvider(
                (syncId, playerInv, p) -> new ChestMenu(menuType, syncId, playerInv, container, rows) {
                    @Override
                    public boolean stillValid(Player pl) { return true; }

                    @Override
                    public void clicked(int slotIndex, int button, ContainerInput containerInput, Player clickingPlayer) {
                        handleSlotClick(this.slots, slotIndex, numSlots, clickingPlayer, db);
                    }
                },
                net.minecraft.network.chat.Component.empty().append(org.ssoggy.ssoggysouls.util.MessageUtil.getNoPrefix("skull-menu-title"))
        ));
    }

    @SuppressWarnings("unchecked")
    private static MenuType<ChestMenu> getMenuType(int rows) {
        return switch (rows) {
            case 1 -> (MenuType<ChestMenu>) (MenuType<?>) MenuType.GENERIC_9x1;
            case 2 -> (MenuType<ChestMenu>) (MenuType<?>) MenuType.GENERIC_9x2;
            case 3 -> (MenuType<ChestMenu>) (MenuType<?>) MenuType.GENERIC_9x3;
            case 4 -> (MenuType<ChestMenu>) (MenuType<?>) MenuType.GENERIC_9x4;
            case 5 -> (MenuType<ChestMenu>) (MenuType<?>) MenuType.GENERIC_9x5;
            default -> (MenuType<ChestMenu>) (MenuType<?>) MenuType.GENERIC_9x6;
        };
    }

    static void handleSlotClick(List<net.minecraft.world.inventory.Slot> slots, int slotIndex, int numSlots, Player clickingPlayer, DatabaseManager db) {
        if (slots != null && slotIndex >= 0 && slotIndex < numSlots && slotIndex < slots.size()) {
            net.minecraft.world.inventory.Slot slot = slots.get(slotIndex);
            if (slot != null) {
                ItemStack clicked = slot.getItem();
                handleMenuClick(clicked, clickingPlayer, db);
            }
        }
    }

    static void handleMenuClick(ItemStack clicked, Player clickingPlayer, DatabaseManager db) {
        if (clicked != null && !clicked.isEmpty() && clicked.is(Items.PLAYER_HEAD)) {
            ResolvableProfile profile = clicked.get(DataComponents.PROFILE);
            if (profile != null && profile.partialProfile() != null && profile.partialProfile().id() != null) {
                java.util.UUID ownerUuid = profile.partialProfile().id();
                String name = profile.name().orElse("Unknown");
                if (!(clickingPlayer instanceof ServerPlayer spe)) {
                    return;
                }

                // Close immediately (we're on the server thread) so repeated clicks can't queue extra heads
                spe.closeContainer();

                CompletableFuture.runAsync(() -> {
                    PlayerData data = db.getPlayer(ownerUuid);
                    spe.level().getServer().execute(() -> {
                        if (data == null || !data.isDead()) {
                            spe.sendSystemMessage(MessageUtil.get("skull-already-revived", "player", name));
                            return;
                        }

                        ItemStack realHead = new ItemStack(Items.PLAYER_HEAD);
                        realHead.set(DataComponents.PROFILE, profile);
                        realHead.set(DataComponents.CUSTOM_NAME, Component.literal(name + "'s Head").withStyle(net.minecraft.ChatFormatting.YELLOW));
                        realHead.set(DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(java.util.List.of(
                                org.ssoggy.ssoggysouls.util.MessageUtil.getNoPrefix("head-lore-fallen"),
                                org.ssoggy.ssoggysouls.util.MessageUtil.getNoPrefix("head-lore-place"))));

                        if (!spe.getInventory().add(realHead)) {
                            spe.drop(realHead, false, net.minecraft.util.Prediction.SERVER_ONLY);
                        }
                        spe.sendSystemMessage(MessageUtil.get("skull-received-head", "player", name));
                        spe.level().playSound(null, spe.getX(), spe.getY(), spe.getZ(),
                                net.minecraft.sounds.SoundEvents.ITEM_PICKUP, net.minecraft.sounds.SoundSource.PLAYERS, 0.6f, 1.4f);
                    });
                });
            }
        }
    }

    private static boolean canUseReviveFeatures(ServerPlayer player, PlayerData data) {
        if (data == null) {
            return false;
        }

        if (data.isDead()) {
            player.sendSystemMessage(MessageUtil.get("skull-cannot-revive-dead"));
            return false;
        }

        return true;
    }

    private static void refreshPlayerDataAsync(ServerPlayer player, DatabaseManager db) {
        CompletableFuture.runAsync(() -> {
            PlayerData freshData = db.getPlayer(player.getUUID());
            if (freshData != null && !freshData.isDead()) {
                player.sendSystemMessage(MessageUtil.get("skull-data-reloaded"));
            }
        });
    }

    private static ItemStack createMenuHead(PlayerData data) {
        ItemStack head = new ItemStack(Items.PLAYER_HEAD);
        head.set(DataComponents.PROFILE, ResolvableProfile.createResolved(new GameProfile(
                data.getUuid(),
                data.getUsername()
        )));
        head.set(DataComponents.CUSTOM_NAME, Component.literal(data.getUsername()).withStyle(net.minecraft.ChatFormatting.RED));
        java.util.List<Component> lore = new java.util.ArrayList<>();
        lore.add(org.ssoggy.ssoggysouls.util.MessageUtil.getNoPrefix("skull-menu-status"));
        if (data.getLastDeath() > 0) {
            lore.add(org.ssoggy.ssoggysouls.util.MessageUtil.getNoPrefix("skull-menu-died",
                    "time", new java.text.SimpleDateFormat("MMM d, HH:mm").format(new java.util.Date(data.getLastDeath()))));
        }
        lore.add(Component.empty());
        lore.add(org.ssoggy.ssoggysouls.util.MessageUtil.getNoPrefix("skull-menu-click"));
        head.set(DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(lore));
        return head;
    }

    public static ItemStack createReviveSkullItem() {
        ItemStack item = new ItemStack(Items.PLAYER_HEAD);
        item.set(DataComponents.CUSTOM_NAME, Component.literal("Revive Skull")
                .withStyle(net.minecraft.ChatFormatting.LIGHT_PURPLE, net.minecraft.ChatFormatting.BOLD));
        item.set(DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(java.util.List.of(
                org.ssoggy.ssoggysouls.util.MessageUtil.getNoPrefix("skull-item-lore-desc"),
                Component.empty(),
                org.ssoggy.ssoggysouls.util.MessageUtil.getNoPrefix("skull-item-lore-use"))));

        CompoundTag tag = new CompoundTag();
        tag.putBoolean("ReviveSkull", true);
        item.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));

        return item;
    }

    public static boolean isReviveSkull(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.has(DataComponents.CUSTOM_DATA)) return false;
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.copyTag().contains("ReviveSkull");
    }
}
