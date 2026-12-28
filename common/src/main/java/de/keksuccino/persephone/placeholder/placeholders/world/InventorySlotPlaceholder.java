package de.keksuccino.persephone.placeholder.placeholders.world;

import de.keksuccino.persephone.math.MathUtils;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderCategory;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.function.Function;

/**
 * Something about the item in the inventory slot with the number of the value {@code slot}.
 */
public final class InventorySlotPlaceholder extends WorldPlaceholder {

    private static final String SLOT = "slot";

    private final Function<ItemStack, String> value;

    /**
     * @param fallback The text outside of worlds and for invalid slots.
     * @param value Gets an empty item for empty slots. Can return NULL if there is no value, which also returns the fallback.
     */
    public InventorySlotPlaceholder(@NotNull String id, @NotNull String fallback, @NotNull Function<ItemStack, String> value) {
        super(id, PlaceholderCategory.WORLD, fallback, SLOT, "0");
        this.value = Objects.requireNonNull(value);
    }

    /**
     * @return The key of the item, which is {@code minecraft:air} for empty slots.
     */
    @NotNull
    static String getItemKey(@NotNull ItemStack item) {
        return BuiltInRegistries.ITEM.getKey(item.getItem()).toString();
    }

    @Nullable
    static String getCount(@NotNull ItemStack item) {
        return item.isEmpty() ? null : String.valueOf(item.getCount());
    }

    @Nullable
    static String getFoodPoints(@NotNull ItemStack item) {
        FoodProperties food = item.get(DataComponents.FOOD);
        return (food != null) ? String.valueOf((float) food.nutrition()) : null;
    }

    @Override
    @Nullable
    protected String read(@NotNull DeserializedPlaceholderString dps, @NotNull LocalPlayer player, @NotNull ClientLevel level) {
        ItemStack item = getItem(dps, player);
        return (item != null) ? this.value.apply(item) : null;
    }

    /**
     * @return An empty item if the slot is empty or too high, or NULL if the value isn't a valid slot number.
     */
    @Nullable
    static ItemStack getItem(@NotNull DeserializedPlaceholderString dps, @NotNull LocalPlayer player) {
        int slot = MathUtils.parseInt(dps.getValue(SLOT), -1);
        // Too high slots are fine for the inventory, but it throws an exception for negative ones
        return (slot >= 0) ? player.getInventory().getItem(slot) : null;
    }

}
