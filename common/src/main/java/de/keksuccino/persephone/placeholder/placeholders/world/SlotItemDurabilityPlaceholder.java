package de.keksuccino.persephone.placeholder.placeholders.world;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.placeholders.SharedParameters;
import de.keksuccino.persephone.registry.Category;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * How much durability the item in an inventory slot has left, already lost or has at most.
 */
public final class SlotItemDurabilityPlaceholder extends WorldPlaceholder {

    private static final Parameter FORMAT = Parameter.builder("format", ParameterType.CHOICE).option("current", "remaining").options("max", "damage").option("percentage", "percent").defaultValue("current").optional().build();

    public SlotItemDurabilityPlaceholder() {
        super("slot_item_durability", Category.PLAYER, "0", SharedParameters.SLOT, FORMAT);
    }

    @Override
    @Nullable
    protected String read(@NotNull DeserializedPlaceholderString dps, @NotNull LocalPlayer player, @NotNull ClientLevel level) {
        ItemStack item = InventorySlotPlaceholder.getItem(dps, player);
        if ((item == null) || !item.isDamageableItem()) return null;
        return format(dps.getChoice(FORMAT), item.getDamageValue(), item.getMaxDamage());
    }

    /**
     * @param format One of the options of the parameter.
     */
    @NotNull
    static String format(@NotNull String format, int damage, int max) {
        int current = Math.max(0, max - damage);
        int value = switch (format) {
            case "max" -> max;
            case "damage" -> damage;
            case "percentage" -> (max > 0) ? Math.round((current / (float) max) * 100.0F) : 0;
            default -> current;
        };
        return String.valueOf(value);
    }

}
