package de.keksuccino.persephone.placeholder.placeholders.world;

import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderCategory;
import de.keksuccino.persephone.player.HudInfo;
import de.keksuccino.persephone.text.ComponentConverter;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The title or subtitle of the HUD, as text with formatting codes or as JSON component.
 */
public final class CurrentTitlePlaceholder extends WorldPlaceholder {

    public CurrentTitlePlaceholder() {
        super("current_title", PlaceholderCategory.WORLD, "", "is_subtitle", "false", "as_json", "false");
    }

    @Override
    @Nullable
    protected String read(@NotNull DeserializedPlaceholderString dps, @NotNull LocalPlayer player, @NotNull ClientLevel level) {
        Component title = dps.getBoolean("is_subtitle", false) ? HudInfo.getSubtitle() : HudInfo.getTitle();
        return (title != null) ? toText(title, dps.getBoolean("as_json", false), level.registryAccess()) : null;
    }

    @NotNull
    static String toText(@NotNull Component component, boolean asJson, @NotNull HolderLookup.Provider registries) {
        return asJson ? ComponentConverter.toJson(component, registries) : ComponentConverter.toLegacyText(component);
    }

}
