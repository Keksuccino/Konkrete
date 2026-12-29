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
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The title or subtitle of the HUD, as text with formatting codes or as JSON component.
 */
public final class CurrentTitlePlaceholder extends WorldPlaceholder {

    private static final Parameter SUBTITLE = Parameter.builder("is_subtitle", ParameterType.BOOLEAN).defaultValue("false").optional().build();

    public CurrentTitlePlaceholder() {
        super("current_title", Category.WORLD, "", SUBTITLE, SharedParameters.AS_JSON);
    }

    @Override
    @Nullable
    protected String read(@NotNull DeserializedPlaceholderString dps, @NotNull LocalPlayer player, @NotNull ClientLevel level) {
        Component title = dps.getBoolean(SUBTITLE) ? HudInfo.getSubtitle() : HudInfo.getTitle();
        return (title != null) ? toText(title, dps.getBoolean(SharedParameters.AS_JSON), level.registryAccess()) : null;
    }

    @NotNull
    static String toText(@NotNull Component component, boolean asJson, @NotNull HolderLookup.Provider registries) {
        return asJson ? ComponentConverter.toJson(component, registries) : ComponentConverter.toLegacyText(component);
    }

}
