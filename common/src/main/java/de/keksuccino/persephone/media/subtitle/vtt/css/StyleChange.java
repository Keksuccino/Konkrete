package de.keksuccino.persephone.media.subtitle.vtt.css;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What a declaration of a style sheet does to an element.
 */
@FunctionalInterface
interface StyleChange {

    void apply(@NotNull CueStyle style, @NotNull Context context);

    /**
     * What values can depend on.
     *
     * @param parent The finished style around the element.
     * @param original The style of the element without any style sheet.
     * @param fontSize The size of the font that the element has in the end, in pixels. The declaration for it can come after the ones that depend on it.
     */
    record Context(@NotNull Viewport viewport, @NotNull CueStyle parent, @NotNull CueStyle original, double fontSize) {

        /**
         * For everything apart from the size of the font itself.
         */
        double toPixels(@NotNull CssLength length) {
            return length.toPixels(new CssLength.Context(this.viewport, this.fontSize, this.fontSize));
        }

    }

    /**
     * Adds another change that happens after this one.
     */
    @NotNull
    default StyleChange then(@Nullable StyleChange next) {
        if (next == null) return this;
        return (style, context) -> {
            this.apply(style, context);
            next.apply(style, context);
        };
    }

}
