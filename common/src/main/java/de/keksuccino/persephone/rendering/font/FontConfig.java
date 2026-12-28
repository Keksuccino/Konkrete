package de.keksuccino.persephone.rendering.font;

import net.minecraft.server.packs.resources.IoSupplier;
import org.jetbrains.annotations.NotNull;
import java.util.List;
import java.util.Map;

/**
 * Everything a {@link SmoothFont.Builder} collected.
 */
record FontConfig(@NotNull String name, @NotNull IoSupplier<List<FontFile>> files, @NotNull List<FontFile> emojiFiles, @NotNull Map<FontVariant, List<FontFile>> variantFiles, @NotNull Map<String, List<FontFile>> languageOrders, float baseSize, float lineHeight, float lineHeightOffset, float yOffset, float emojiScale, boolean backgroundLoading, boolean centered, int atlasPageSize) {
}
