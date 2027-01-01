package de.keksuccino.persephone.event.client;

import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Finds out when the mouse starts to hover another item. Moving away from an item and back to it counts again. What the mouse already hovers when the detector starts is no change.
 */
final class ItemHoverDetector {

    private boolean started = false;
    @Nullable
    private Slot slot;
    /** A copy, because the game changes the items in slots all the time. */
    @NotNull
    private ItemStack item = ItemStack.EMPTY;

    /**
     * Has to get called in every frame, also while no screen is open.
     *
     * @param hoveredSlot NULL if the mouse is over no slot.
     * @return A copy of the item if the mouse didn't hover it in the last frame, otherwise NULL.
     */
    @Nullable
    ItemStack update(@Nullable Slot hoveredSlot) {
        boolean first = !this.started;
        this.started = true;
        ItemStack hoveredItem = (hoveredSlot != null) ? hoveredSlot.getItem() : ItemStack.EMPTY;
        if (hoveredItem.isEmpty()) {
            this.slot = null;
            this.item = ItemStack.EMPTY;
            return null;
        }
        if ((hoveredSlot == this.slot) && ItemStack.isSameItemSameComponents(hoveredItem, this.item)) return null;
        this.slot = hoveredSlot;
        this.item = hoveredItem.copy();
        return first ? null : this.item;
    }

}
