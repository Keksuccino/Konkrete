package de.keksuccino.persephone.media.subtitle.vtt.css;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;

/**
 * Selectors with the declarations that count for everything they match.
 */
record StyleRule(@NotNull List<Target> targets, @NotNull List<Declaration> declarations) {

    /**
     * What one selector of the rule stands for.
     *
     * @param region If it's for regions, otherwise it's for cues.
     * @param matcher For the elements of a cue.
     * @param regionId Only regions with this ID. NULL for all of them.
     * @param usesTime If it can match other elements while the cue is visible.
     */
    record Target(boolean region, @NotNull NodeMatcher matcher, @Nullable String regionId, boolean usesTime) {
    }

    /**
     * A property with its value.
     *
     * @param setsFontSize If it can change the size of the font, which the values of all others can depend on.
     * @param affectsLayout If any of its properties can move something, see {@link StyleProperty#affectsLayout}.
     */
    record Declaration(@NotNull StyleChange change, boolean setsFontSize, boolean affectsLayout, boolean important) {
    }

}
