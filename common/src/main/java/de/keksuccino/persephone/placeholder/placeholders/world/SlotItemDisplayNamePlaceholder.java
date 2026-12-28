package de.keksuccino.persephone.placeholder.placeholders.world;

import de.keksuccino.persephone.math.MathUtils;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderCategory;
import de.keksuccino.persephone.player.HudInfo;
import de.keksuccino.persephone.text.ComponentConverter;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The name of the item in an inventory slot, as JSON component with the color of its rarity. For the hotbar slots of spectators, it's the text of the spectator menu.
 */
public final class SlotItemDisplayNamePlaceholder extends WorldPlaceholder {

    private static final int LAST_HOTBAR_SLOT = 8;

    public SlotItemDisplayNamePlaceholder() {
        super("slot_item_display_name_fm", PlaceholderCategory.WORLD, "", "slot", "slot_number", "ignore_spectator", "false");
    }

    @Override
    @Nullable
    protected String read(@NotNull DeserializedPlaceholderString dps, @NotNull LocalPlayer player, @NotNull ClientLevel level) {
        int slot = MathUtils.parseInt(dps.getValue("slot"), -1);
        if ((slot >= 0) && (slot <= LAST_HOTBAR_SLOT) && player.isSpectator() && !dps.getBoolean("ignore_spectator", false)) {
            Component text = HudInfo.getSpectatorMenuText();
            return (text != null) ? ComponentConverter.toJson(text, level.registryAccess()) : null;
        }
        ItemStack item = InventorySlotPlaceholder.getItem(dps, player);
        return ((item != null) && !item.isEmpty()) ? getDisplayName(item, level.registryAccess()) : null;
    }

    @NotNull
    static String getDisplayName(@NotNull ItemStack item, @Nullable HolderLookup.Provider registries) {
        return ComponentConverter.toJson(Component.empty().append(item.getHoverName()).withStyle(item.getRarity().color()), registries);
    }

}
