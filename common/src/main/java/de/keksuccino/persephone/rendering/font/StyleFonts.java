package de.keksuccino.persephone.rendering.font;

import net.minecraft.network.chat.FontDescription;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The smooth fonts that text can use through the font ID in its style.
 */
final class StyleFonts {

    private static final Map<Identifier, SmoothFont> FONTS = new ConcurrentHashMap<>();

    private StyleFonts() {
    }

    static void register(@NotNull Identifier id, @NotNull SmoothFont font) {
        FONTS.put(id, font);
        FontLifecycle.invalidateLayouts();
    }

    @Nullable
    static SmoothFont get(@NotNull FontDescription description) {
        return (description instanceof FontDescription.Resource(Identifier id)) ? FONTS.get(id) : null;
    }

}
