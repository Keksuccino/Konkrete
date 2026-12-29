package de.keksuccino.persephone.media.subtitle.font;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;

/**
 * The names that scripts can use for a font.
 *
 * @param families Names of the family in all languages, like "Arial". Bold and italic fonts of a family normally have the same ones.
 * @param otherFamilies More names of the family that Windows doesn't know: the ones for Macintosh, and typographic families, which also have fonts with weights like "Light" or "Black" in them.
 * @param fullNames Names of this single font in all languages, like "Arial Bold".
 * @param postScriptName Technical name without spaces, like "Arial-BoldMT".
 */
@ApiStatus.Internal
public record FontNames(@NotNull List<String> families, @NotNull List<String> otherFamilies, @NotNull List<String> fullNames, @Nullable String postScriptName) {
}
