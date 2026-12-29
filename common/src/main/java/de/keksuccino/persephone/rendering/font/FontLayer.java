package de.keksuccino.persephone.rendering.font;

import net.minecraft.server.packs.resources.IoSupplier;
import org.jetbrains.annotations.NotNull;
import java.util.List;
import java.util.Map;

/**
 * Files that belong together, and in which order they get searched for a character. Fonts can have multiple layers, and a layer only gets searched for characters that none of the layers above it can draw.
 *
 * @param files everything that isn't an emoji and has no variant of its own
 * @param languageOrders The files that come first while the game uses a language. Its other files come after them.
 * @param capHeight The height of the upper case letters compared to the text size, to give all letters the same size as the ones of the main file. 0 if they should keep their own size.
 */
record FontLayer(@NotNull IoSupplier<List<FontFile>> files, @NotNull List<FontFile> emojiFiles, @NotNull Map<FontVariant, List<FontFile>> variantFiles, @NotNull Map<String, List<FontFile>> languageOrders, float capHeight) {
}
