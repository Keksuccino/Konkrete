package de.keksuccino.persephone.item;

import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;

/**
 * Helpers for inventories. The slots of a player are the hotbar (0 to 8), the rest of the inventory (9 to 35), then feet, legs, chest and head (36 to 39), the offhand (40), and the body armor and saddle of animals (41 and 42), which players normally don't have.
 */
public final class InventoryUtils {

    private InventoryUtils() {
    }

    /**
     * Unlike the method of the inventory itself, this never fails if the slot doesn't exist.
     */
    @NotNull
    public static ItemStack getItem(@NotNull Container inventory, int slot) {
        return ((slot >= 0) && (slot < inventory.getContainerSize())) ? inventory.getItem(slot) : ItemStack.EMPTY;
    }

    /**
     * @return How many items there are together, no matter which ones. {@link Container#countItem} counts a single one.
     */
    public static int countItems(@NotNull Container inventory) {
        int count = 0;
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            count += inventory.getItem(slot).getCount();
        }
        return count;
    }

}
