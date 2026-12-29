package de.keksuccino.persephone.placeholder.placeholders.world;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterLookups;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.registry.Category;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * How many items of a type the player has, or how many items at all.
 */
public final class InventoryItemCountPlaceholder extends WorldPlaceholder {

    private static final Parameter ITEM = Parameter.builder("item", ParameterType.LOOKUP).lookup(ParameterLookups.ITEMS).defaultValue("minecraft:stone").optional().build();

    public InventoryItemCountPlaceholder() {
        super("inventory_item_count", Category.PLAYER, "0", ITEM);
    }

    @Override
    @Nullable
    protected String read(@NotNull DeserializedPlaceholderString dps, @NotNull LocalPlayer player, @NotNull ClientLevel level) {
        String key = dps.getValue(ITEM);
        if ((key == null) || key.isBlank()) return String.valueOf(count(player.getInventory(), null));
        Identifier id = Identifier.tryParse(key.trim());
        Item item = (id != null) ? BuiltInRegistries.ITEM.getOptional(id).orElse(null) : null;
        return (item != null) ? String.valueOf(count(player.getInventory(), item)) : null;
    }

    /**
     * @param item NULL counts all items.
     */
    static int count(@NotNull Inventory inventory, @Nullable Item item) {
        int count = 0;
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (!stack.isEmpty() && ((item == null) || (stack.getItem() == item))) count += stack.getCount();
        }
        return count;
    }

}
