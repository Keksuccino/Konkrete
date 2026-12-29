package de.keksuccino.persephone.media.subtitle.ass.script;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * An override tag with its arguments. {@link AssTagType} describes all of them.
 */
public final class AssTag implements AssItem {

    private static final double[] NO_VALUES = {};
    private static final AssTag[] NO_TAGS = {};

    private final AssTagType type;
    private final double[] values;
    @Nullable
    private final String fontName;
    @Nullable
    private final AssStyle style;
    @Nullable
    private final AssShape shape;
    private final AssTag[] tags;

    private AssTag(@NotNull AssTagType type, double @NotNull [] values, @Nullable String fontName, @Nullable AssStyle style, @Nullable AssShape shape, @NotNull AssTag @NotNull [] tags) {
        this.type = type;
        this.values = values;
        this.fontName = fontName;
        this.style = style;
        this.shape = shape;
        this.tags = tags;
    }

    @NotNull
    static AssTag of(@NotNull AssTagType type, double @NotNull ... values) {
        return new AssTag(type, values, null, null, null, NO_TAGS);
    }

    @NotNull
    static AssTag ofFont(@Nullable String fontName) {
        return new AssTag(AssTagType.FONT_NAME, NO_VALUES, fontName, null, null, NO_TAGS);
    }

    @NotNull
    static AssTag ofStyle(@Nullable AssStyle style) {
        return new AssTag(AssTagType.RESET, NO_VALUES, null, style, null, NO_TAGS);
    }

    @NotNull
    static AssTag ofShape(@NotNull AssTagType type, @NotNull AssShape shape, double scale) {
        return new AssTag(type, new double[] {scale}, null, null, shape, NO_TAGS);
    }

    @NotNull
    static AssTag ofAnimation(double start, double end, double acceleration, @NotNull AssTag @NotNull [] tags) {
        return new AssTag(AssTagType.ANIMATION, new double[] {start, end, acceleration}, null, null, null, tags);
    }

    @NotNull
    public AssTagType getType() {
        return this.type;
    }

    /**
     * False if the tag goes back to the value of the style, or to the default value for things that don't belong to a style. That's something else than the value 0.
     */
    public boolean hasValue() {
        return (this.values.length > 0) || (this.fontName != null) || (this.style != null);
    }

    /**
     * The first or only number. Only allowed if {@link #hasValue()} is true.
     */
    public double getValue() {
        return this.values[0];
    }

    /**
     * One of several numbers, starting with 0. {@link AssTagType} tells which ones there are.
     */
    public double getValue(int index) {
        return this.values[index];
    }

    /**
     * Only for {@link AssTagType#FONT_NAME}. NULL for the font of the style.
     */
    @Nullable
    public String getFontName() {
        return this.fontName;
    }

    /**
     * Only for {@link AssTagType#RESET}. NULL for the style of the event, which is also what happens if the script has no style with this name.
     */
    @Nullable
    public AssStyle getStyle() {
        return this.style;
    }

    /**
     * Only for {@link AssTagType#SHAPE_CLIP} and {@link AssTagType#INVERSE_SHAPE_CLIP}, which always have it.
     */
    @Nullable
    public AssShape getShape() {
        return this.shape;
    }

    /**
     * Only for {@link AssTagType#ANIMATION}, empty for all others. Nobody is allowed to change the array.
     */
    @NotNull
    public AssTag @NotNull [] getTags() {
        return this.tags;
    }

}
