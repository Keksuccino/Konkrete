package de.keksuccino.persephone.event.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundTakeItemEntityPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SignApplicator;
import net.minecraft.world.level.block.SignBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Gets called by the mixins when the own player does something with an item, and fires the events of {@link ItemEvents} for it.
 */
@ApiStatus.Internal
public final class ItemActions {

    /** What {@link Arrow#getColor()} returns for normal arrows. */
    private static final int COLOR_WITHOUT_POTION = -1;

    private ItemActions() {
    }

    // ---------------------------------------- Picking Up and Dropping ----------------------------------------

    /**
     * Has to get called before the game takes the items out of the entity.
     */
    public static void onPickedUp(@NotNull ClientboundTakeItemEntityPacket packet) {
        LocalPlayer player = Minecraft.getInstance().player;
        // The server sends this for everyone who picks up something, also for mobs
        if (!ItemEvents.PICKED_UP.hasListeners() || (player == null) || (packet.playerId() != player.getId())) return;
        ItemStack item = getPickedUpItem(player.level().getEntity(packet.itemId()), packet.amount());
        if (!item.isEmpty()) EndOfTick.fire(ItemEvents.PICKED_UP, item);
    }

    /**
     * @return A new stack, empty if the entity is no item, like an experience orb.
     */
    @NotNull
    static ItemStack getPickedUpItem(@Nullable Entity entity, int amount) {
        ItemStack item = switch (entity) {
            case ItemEntity itemEntity -> itemEntity.getItem();
            // The server only sends the color of the potion, and all other arrows know their item on their own
            case Arrow arrow when arrow.getColor() != COLOR_WITHOUT_POTION -> new ItemStack(Items.TIPPED_ARROW);
            case AbstractArrow arrow -> arrow.getPickupItemStackOrigin();
            case null, default -> ItemStack.EMPTY;
        };
        return (amount > 0) ? item.copyWithCount(amount) : ItemStack.EMPTY;
    }

    public static void onDropped(@NotNull Player player, @NotNull ItemStack item) {
        // Spectators can try to throw items out of a chest, but the server never allows that
        if (ItemEvents.DROPPED.hasListeners() && !item.isEmpty() && !player.isSpectator()) EndOfTick.fire(ItemEvents.DROPPED, item.copy());
    }

    // ---------------------------------------- Consuming and Breaking ----------------------------------------

    /**
     * Has to get called before the item gets used up.
     */
    public static void onConsumed(@NotNull ItemStack item) {
        if (ItemEvents.CONSUMED.hasListeners() && !item.isEmpty()) EndOfTick.fire(ItemEvents.CONSUMED, item.copyWithCount(1));
    }

    /**
     * @param item The object that the player has in the slot, and no copy of it.
     */
    public static void onBroken(@NotNull Player player, @NotNull ItemStack item) {
        if (!ItemEvents.BROKEN.hasListeners() || item.isEmpty()) return;
        for (EquipmentSlot slot : EquipmentSlot.VALUES) {
            if (player.getItemBySlot(slot) != item) continue;
            EndOfTick.fire(ItemEvents.BROKEN, new ItemEvents.ItemBreak(item.copy(), slot));
            return;
        }
    }

    // ---------------------------------------- Using ----------------------------------------

    /**
     * @param vanilla Uses the item without a target.
     */
    @NotNull
    public static InteractionResult useItem(@NotNull Player player, @NotNull InteractionHand hand, @NotNull Supplier<InteractionResult> vanilla) {
        ItemStack item = copyUsableItem(player, hand);
        if (item.isEmpty()) return vanilla.get();
        InteractionResult result = vanilla.get();
        if (!isItemUse(result)) return result;
        EndOfTick.fire(ItemEvents.USED, keepsUsingItem(player) ? ItemEvents.ItemUse.onPlayer(item, hand, player) : ItemEvents.ItemUse.withoutTarget(item, hand));
        return result;
    }

    /**
     * @param vanilla Uses the block, or the item on it.
     * @param ignoredItem Returns TRUE after that if the block reacted to the click without the item.
     */
    @NotNull
    public static InteractionResult useItemOnBlock(@NotNull Player player, @NotNull InteractionHand hand, @NotNull BlockPos pos, @NotNull Supplier<InteractionResult> vanilla, @NotNull BooleanSupplier ignoredItem) {
        ItemStack item = copyUsableItem(player, hand);
        if (item.isEmpty()) return vanilla.get();
        // Using the item can change the block, for example dirt to farmland
        BlockState state = player.level().getBlockState(pos);
        InteractionResult result = vanilla.get();
        if (!isItemUse(result) || ignoredItem.getAsBoolean()) return result;
        EndOfTick.fire(ItemEvents.USED, isEatingInsteadOfPlacing(player) ? ItemEvents.ItemUse.onPlayer(item, hand, player) : ItemEvents.ItemUse.onBlock(item, hand, pos, state));
        return result;
    }

    /**
     * Carrots, potatoes and berries are food and a block at once. If the player can't place them on the block that they clicked, they start to eat, and the game returns the same as for clicks that did something with the block.
     * Only tells that right after the click.
     */
    static boolean isEatingInsteadOfPlacing(@NotNull Player player) {
        return keepsUsingItem(player) && (player.getUseItem().getItem() instanceof BlockItem);
    }

    /**
     * Not {@link Player#isUsingItem()}, because that's also TRUE after throwing an eye of ender, which takes no time.
     */
    private static boolean keepsUsingItem(@NotNull Player player) {
        return player.getUseItemRemainingTicks() > 0;
    }

    /**
     * The client doesn't know what the server will do with a sign, so it says that every click with an item worked. But most items only open the editor of the sign.
     */
    public static boolean isSignIgnoringItem(@NotNull BlockState state, @NotNull ItemStack item) {
        return (state.getBlock() instanceof SignBlock) && !(item.getItem() instanceof SignApplicator);
    }

    /**
     * @param vanilla Uses the entity, or the item on it.
     */
    @NotNull
    public static InteractionResult useItemOnEntity(@NotNull Player player, @NotNull InteractionHand hand, @NotNull Entity entity, @NotNull Supplier<InteractionResult> vanilla) {
        ItemStack item = copyUsableItem(player, hand);
        if (item.isEmpty()) return vanilla.get();
        Vec3 position = entity.position();
        InteractionResult result = vanilla.get();
        if (isItemUse(result)) EndOfTick.fire(ItemEvents.USED, ItemEvents.ItemUse.onEntity(item, hand, entity, position));
        return result;
    }

    /**
     * @return How the item is before it gets used. Empty if nobody needs to know it, or if using it can't be an event.
     */
    @NotNull
    private static ItemStack copyUsableItem(@NotNull Player player, @NotNull InteractionHand hand) {
        // The game also returns a success for spectators, because they can open chests
        return (ItemEvents.USED.hasListeners() && !player.isSpectator()) ? player.getItemInHand(hand).copy() : ItemStack.EMPTY;
    }

    /**
     * Asks for the same thing as the game does when it decides if an item was part of an interaction, for example for advancements.
     */
    private static boolean isItemUse(@NotNull InteractionResult result) {
        return (result instanceof InteractionResult.Success success) && success.wasItemInteraction();
    }

}
