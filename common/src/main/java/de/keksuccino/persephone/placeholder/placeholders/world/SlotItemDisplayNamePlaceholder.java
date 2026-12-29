package de.keksuccino.persephone.placeholder.placeholders.world;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.placeholders.SharedParameters;
import de.keksuccino.persephone.player.HudInfo;
import de.keksuccino.persephone.registry.Category;
import de.keksuccino.persephone.text.ComponentConverter;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The name of the item in an inventory slot, as JSON component with the color of its rarity.
 *
 * <p>The HUD never shows the items in the hotbar of spectators. It shows the text of the spectator menu there, so this also returns that text for all hotbar slots of spectators, or nothing while the menu
 * is closed. With {@code ignore_spectator}, it always returns the name of the item.</p>
 *
 * @see HudInfo#getSpectatorMenuText()
 */
public final class SlotItemDisplayNamePlaceholder extends WorldPlaceholder {

    private static final int LAST_HOTBAR_SLOT = 8;
    private static final Parameter IGNORE_SPECTATOR = Parameter.builder("ignore_spectator", ParameterType.BOOLEAN).defaultValue("false").optional().build();

    public SlotItemDisplayNamePlaceholder() {
        super("slot_item_display_name", Category.PLAYER, "", SharedParameters.SLOT, IGNORE_SPECTATOR);
        this.withLegacyIdentifiers("slot_item_display_name_fm");
    }

    @Override
    @Nullable
    protected String read(@NotNull DeserializedPlaceholderString dps, @NotNull LocalPlayer player, @NotNull ClientLevel level) {
        Integer slot = dps.tryGetInt(SharedParameters.SLOT);
        if ((slot != null) && (slot >= 0) && (slot <= LAST_HOTBAR_SLOT) && player.isSpectator() && !dps.getBoolean(IGNORE_SPECTATOR)) {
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
