package de.keksuccino.persephone.rendering.font;

import net.minecraft.client.gui.TextAlignment;
import org.jetbrains.annotations.NotNull;
import java.util.Objects;

/**
 * How text in a {@link SmoothFont} looks. All sizes are in GUI units.
 *
 * <pre>{@code
 * private static final TextSettings TITLE = TextSettings.builder().size(18.0F).shadow(true).alignment(TextAlignment.CENTER).maxWidth(200.0F).maxLines(2).build();
 * }</pre>
 *
 * <p>Never changes after it got built, so it's best to keep it in a constant instead of building it in every frame.</p>
 */
public final class TextSettings {

    /** Letters are about as big as the ones of Minecraft's font at this size. */
    public static final float DEFAULT_SIZE = 10.0F;
    /** Text with the {@link #DEFAULT_SIZE} that starts at its X position, without a shadow and without any limits. */
    public static final TextSettings DEFAULT = builder().build();

    private final float size;
    private final TextAlignment alignment;
    private final float letterSpacing;
    private final float lineSpacing;
    private final float maxWidth;
    private final int maxLines;
    private final boolean multiline;
    private final boolean formattingCodes;
    private final boolean shadow;
    private final float outlineWidth;
    private final int outlineColor;
    private final LayoutOptions layoutOptions;

    private TextSettings(@NotNull Builder builder) {
        this.size = builder.size;
        this.alignment = builder.alignment;
        this.letterSpacing = builder.letterSpacing;
        this.lineSpacing = builder.lineSpacing;
        this.maxWidth = builder.maxWidth;
        this.maxLines = builder.maxLines;
        this.multiline = builder.multiline;
        this.formattingCodes = builder.formattingCodes;
        this.shadow = builder.shadow;
        this.outlineWidth = builder.outlineWidth;
        this.outlineColor = builder.outlineColor;
        this.layoutOptions = new LayoutOptions(this.multiline, this.letterSpacing / this.size, this.maxWidth / this.size, this.maxLines);
    }

    @NotNull
    public static Builder builder() {
        return new Builder();
    }

    /**
     * Creates a builder with the same values, to change some of them.
     */
    @NotNull
    public Builder toBuilder() {
        return new Builder().size(this.size).alignment(this.alignment).letterSpacing(this.letterSpacing).lineSpacing(this.lineSpacing).maxWidth(this.maxWidth).maxLines(this.maxLines).multiline(this.multiline).formattingCodes(this.formattingCodes).shadow(this.shadow).outline(this.outlineWidth, this.outlineColor);
    }

    public float getSize() {
        return this.size;
    }

    @NotNull
    public TextAlignment getAlignment() {
        return this.alignment;
    }

    public float getLetterSpacing() {
        return this.letterSpacing;
    }

    public float getLineSpacing() {
        return this.lineSpacing;
    }

    /** 0 if there is no limit. */
    public float getMaxWidth() {
        return this.maxWidth;
    }

    /** 0 if there is no limit. */
    public int getMaxLines() {
        return this.maxLines;
    }

    public boolean isMultiline() {
        return this.multiline;
    }

    public boolean hasFormattingCodes() {
        return this.formattingCodes;
    }

    public boolean hasShadow() {
        return this.shadow;
    }

    /** 0 if there is no outline. */
    public float getOutlineWidth() {
        return this.outlineWidth;
    }

    public int getOutlineColor() {
        return this.outlineColor;
    }

    @NotNull
    LayoutOptions layoutOptions() {
        return this.layoutOptions;
    }

    public static final class Builder {

        private float size = DEFAULT_SIZE;
        private TextAlignment alignment = TextAlignment.LEFT;
        private float letterSpacing = 0.0F;
        private float lineSpacing = 0.0F;
        private float maxWidth = 0.0F;
        private int maxLines = 0;
        private boolean multiline = true;
        private boolean formattingCodes = true;
        private boolean shadow = false;
        private float outlineWidth = 0.0F;
        private int outlineColor = 0xFF000000;

        private Builder() {
        }

        /**
         * The text size in GUI units. Letters are about as big as the ones of Minecraft's font with the default, which is {@value TextSettings#DEFAULT_SIZE}. It isn't the height of the letters or
         * lines, {@link SmoothFont#getCapHeight(float)} and {@link SmoothFont#getLineHeight(float)} return these.
         *
         * @throws IllegalArgumentException if the size isn't bigger than 0
         */
        @NotNull
        public Builder size(float size) {
            if (!(size > 0.0F) || !Float.isFinite(size)) throw new IllegalArgumentException("The text size has to be bigger than 0, but is " + size);
            this.size = size;
            return this;
        }

        /**
         * Defines what the X position of the text is: the left side of its lines (default), their center or their right side. To center text in an area, draw it at the center of the area. The Y position always is the top of the text,
         * see {@link SmoothFont#getCenteredLineY(float, float)}.
         */
        @NotNull
        public Builder alignment(@NotNull TextAlignment alignment) {
            this.alignment = Objects.requireNonNull(alignment);
            return this;
        }

        /**
         * Gets added between two characters, in GUI units. Can be negative. The default is 0.
         */
        @NotNull
        public Builder letterSpacing(float letterSpacing) {
            this.letterSpacing = letterSpacing;
            return this;
        }

        /**
         * Gets added between two lines, in GUI units. Can be negative. The default is 0, so the lines have the distance the font wants.
         */
        @NotNull
        public Builder lineSpacing(float lineSpacing) {
            this.lineSpacing = lineSpacing;
            return this;
        }

        /**
         * Lines that are wider than this get wrapped, at spaces if possible. Every line has at least one character, even if that is wider.
         *
         * @param maxWidth In GUI units. 0 and negative values mean that there is no limit, so calculated widths have to stay above 0. Otherwise, the text suddenly is a single long line. The default
         * is 0.
         */
        @NotNull
        public Builder maxWidth(float maxWidth) {
            this.maxWidth = Math.max(0.0F, maxWidth);
            return this;
        }

        /**
         * Text that needs more lines than this gets shortened and ends with a "…". 0 means that there is no limit, which is the default. Use 1 together with {@link #maxWidth(float)} for a single line that never gets too long.
         */
        @NotNull
        public Builder maxLines(int maxLines) {
            this.maxLines = Math.max(0, maxLines);
            return this;
        }

        /**
         * If line breaks in the text start new lines, which is the default. Otherwise, they are normal spaces. Text with a {@link #maxWidth(float)} still gets wrapped then, so also use
         * {@link #maxLines(int)} with 1 for text that always has to stay in a single line.
         */
        @NotNull
        public Builder multiline(boolean multiline) {
            this.multiline = multiline;
            return this;
        }

        /**
         * If formatting codes like {@code §a} in strings change how the text looks, which is the default. Turn this off for text fields, so everything people type stays visible and in the same order, also in languages like Arabic. Components aren't affected.
         */
        @NotNull
        public Builder formattingCodes(boolean formattingCodes) {
            this.formattingCodes = formattingCodes;
            return this;
        }

        /**
         * Draws a shadow like the one of normal Minecraft text. Off by default. Parts of a component with a shadow color in their style always have a shadow in that color.
         */
        @NotNull
        public Builder shadow(boolean shadow) {
            this.shadow = shadow;
            return this;
        }

        /**
         * Draws an outline around the letters. Colored emojis have none. The outline doesn't count for the measured size of the text, so leave some space for it.
         *
         * @param width In GUI units, 0 for no outline. The outline of smooth letters never gets thicker than about 15 pixels of the screen.
         * @param color in the ARGB format, gets more transparent together with the text
         */
        @NotNull
        public Builder outline(float width, int color) {
            this.outlineWidth = Math.max(0.0F, width);
            this.outlineColor = color;
            return this;
        }

        @NotNull
        public TextSettings build() {
            return new TextSettings(this);
        }

    }

}
