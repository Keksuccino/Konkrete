package de.keksuccino.persephone.rendering.font;

import org.jetbrains.annotations.NotNull;
import java.util.List;

/**
 * Everything a {@link SmoothFont.Builder} collected.
 *
 * @param layers the first one has the main file of the font
 */
record FontConfig(@NotNull String name, @NotNull List<FontLayer> layers, float baseSize, float lineHeight, float lineHeightOffset, float yOffset, float emojiScale, boolean backgroundLoading, boolean centered, int atlasPageSize) {
}
