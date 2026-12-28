package de.keksuccino.persephone.placeholder.placeholders.world;

import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderCategory;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * How much durability the item in an inventory slot has left, already lost or has at most.
 */
public final class SlotItemDurabilityPlaceholder extends WorldPlaceholder {

    public SlotItemDurabilityPlaceholder() {
        super("slot_item_durability", PlaceholderCategory.WORLD, "0", "slot", "0", "format", "current");
    }

    @Override
    @Nullable
    protected String read(@NotNull DeserializedPlaceholderString dps, @NotNull LocalPlayer player, @NotNull ClientLevel level) {
        ItemStack item = InventorySlotPlaceholder.getItem(dps, player);
        if ((item == null) || !item.isDamageableItem()) return null;
        return format(dps.getString("format", "current"), item.getDamageValue(), item.getMaxDamage());
    }

    /**
     * @param format Unknown formats count as {@code current}.
     */
    @NotNull
    static String format(@NotNull String format, int damage, int max) {
        int current = Math.max(0, max - damage);
        int value = switch (format.toLowerCase(Locale.ROOT)) {
            case "max" -> max;
            case "damage" -> damage;
            case "percentage", "percent" -> (max > 0) ? Math.round((current / (float) max) * 100.0F) : 0;
            default -> current;
        };
        return String.valueOf(value);
    }

}
