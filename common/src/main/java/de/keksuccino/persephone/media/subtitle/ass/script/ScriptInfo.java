package de.keksuccino.persephone.media.subtitle.ass.script;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.charset.StandardCharsets;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/**
 * The head of a script, with the default values for everything that is missing. Only {@link ScriptReader} changes it.
 */
final class ScriptInfo {

    /** The resolution of scripts that don't tell it. */
    private static final int DEFAULT_WIDTH = 384;
    private static final int DEFAULT_HEIGHT = 288;

    /** Which version of the format it is, or NULL as long as nothing told it. */
    @Nullable
    private ScriptVersion version;
    private int width;
    private int height;
    private int layoutWidth;
    private int layoutHeight;
    private int wrapStyle;
    private boolean borderScaled;
    private boolean kerned;
    @Nullable
    private String language;
    private ColorMatrix colorMatrix = ColorMatrix.DEFAULT;
    /** All lines that the script really has. */
    private final Set<Key> foundKeys = EnumSet.noneOf(Key.class);

    ScriptInfo() {
    }

    /**
     * For a script that isn't made out of a file. Nobody matched its colors to a video, so they stay like they are.
     */
    ScriptInfo(int width, int height) {
        this.width = width;
        this.height = height;
        this.borderScaled = true;
        this.colorMatrix = ColorMatrix.NONE;
    }

    /**
     * Reads a line of the section, if it's one that means something.
     */
    void readLine(byte @NotNull [] data, int start, int end) {
        for (Key key : Key.VALUES) {
            if (!ScriptReader.startsWith(data, start, end, key.name)) continue;
            this.foundKeys.add(key);
            this.setValue(key, data, start + key.name.length, end);
            return;
        }
    }

    private void setValue(Key key, byte[] data, int start, int end) {
        switch (key) {
            case WIDTH -> this.width = NumberReader.parseField(data, start, end);
            case HEIGHT -> this.height = NumberReader.parseField(data, start, end);
            case LAYOUT_WIDTH -> this.layoutWidth = NumberReader.parseField(data, start, end);
            case LAYOUT_HEIGHT -> this.layoutHeight = NumberReader.parseField(data, start, end);
            case WRAP_STYLE -> this.wrapStyle = NumberReader.parseField(data, start, end);
            case SCALED_BORDER -> this.borderScaled = parseBoolean(data, start, end);
            case KERNING -> this.kerned = parseBoolean(data, start, end);
            case COLOR_MATRIX -> this.colorMatrix = parseColorMatrix(getText(data, start, end));
            case LANGUAGE -> {
                while ((start < end) && NumberReader.isSpace(data[start])) start++;
                this.language = (start < end) ? new String(data, start, Math.min(2, end - start), StandardCharsets.ISO_8859_1) : null;
            }
            case VERSION -> this.readVersion(getText(data, start, end));
            case TIMER, FFMPEG -> {
            }
        }
    }

    private static String getText(byte[] data, int start, int end) {
        start = FieldReader.skipSpaces(data, start, end);
        return new String(data, start, FieldReader.trimEnd(data, start, end) - start, StandardCharsets.ISO_8859_1);
    }

    private static boolean parseBoolean(byte[] data, int start, int end) {
        start = FieldReader.skipSpaces(data, start, end);
        if (((end - start) >= 3) && new String(data, start, 3, StandardCharsets.ISO_8859_1).equalsIgnoreCase("yes")) return true;
        return NumberReader.parseInt(data, start, end, 10) > 0;
    }

    private static ColorMatrix parseColorMatrix(String name) {
        return switch (name.toLowerCase(Locale.ROOT)) {
            case "" -> ColorMatrix.DEFAULT;
            case "none" -> ColorMatrix.NONE;
            case "tv.601" -> ColorMatrix.BT601_LIMITED;
            case "pc.601" -> ColorMatrix.BT601_FULL;
            case "tv.709" -> ColorMatrix.BT709_LIMITED;
            case "pc.709" -> ColorMatrix.BT709_FULL;
            case "tv.240m" -> ColorMatrix.SMPTE240M_LIMITED;
            case "pc.240m" -> ColorMatrix.SMPTE240M_FULL;
            case "tv.fcc" -> ColorMatrix.FCC_LIMITED;
            case "pc.fcc" -> ColorMatrix.FCC_FULL;
            default -> ColorMatrix.UNKNOWN;
        };
    }

    /**
     * Only the end of the value counts, so it doesn't matter if there is a "v" in front of the number.
     */
    private void readVersion(String value) {
        if (value.endsWith("4.00+")) {
            this.version = ScriptVersion.ASS;
        } else if (value.endsWith("4.00")) {
            this.version = ScriptVersion.SSA;
        }
    }

    void setVersion(@NotNull ScriptVersion version) {
        this.version = version;
    }

    @Nullable
    ScriptVersion getVersion() {
        return this.version;
    }

    /**
     * Scripts whose {@code Format} lines aren't the ones of the specification count as scripts with scaled borders, if they don't tell it themselves. They never worked in the original renderers anyway, and were made for the ones
     * that had it as the default.
     */
    void onFormatLine(@NotNull FormatLine format, @NotNull FormatLine standard) {
        if (!this.foundKeys.contains(Key.SCALED_BORDER) && !format.equals(standard)) this.borderScaled = true;
    }

    /**
     * Subtitles of other formats that FFmpeg turned into scripts between 2014 and 2020 need scaled borders, but don't tell it. They can be recognized by their head, which has exactly these lines and only one style.
     */
    void onEventFormatLine(@NotNull StyleTable styles) {
        if (this.foundKeys.equals(EnumSet.of(Key.VERSION, Key.WIDTH, Key.HEIGHT, Key.FFMPEG)) && styles.isOnlyDefault()) this.borderScaled = true;
    }

    int getWidth() {
        if (this.width > 0) return this.width;
        if (this.height <= 0) return DEFAULT_WIDTH;
        return (this.height == 1024) ? 1280 : (int) Math.min(this.height + (this.height / 3L), Integer.MAX_VALUE);
    }

    int getHeight() {
        if (this.height > 0) return this.height;
        if (this.width <= 0) return DEFAULT_HEIGHT;
        return (this.width == 1280) ? 1024 : Math.max(1, (this.width - 1) - ((this.width - 1) / 4));
    }

    private boolean hasLayoutSize() {
        return (this.layoutWidth > 0) && (this.layoutHeight > 0);
    }

    int getLayoutWidth() {
        return this.hasLayoutSize() ? this.layoutWidth : 0;
    }

    int getLayoutHeight() {
        return this.hasLayoutSize() ? this.layoutHeight : 0;
    }

    int getWrapStyle() {
        return this.wrapStyle;
    }

    boolean isBorderScaled() {
        return this.borderScaled;
    }

    boolean isKerned() {
        return this.kerned;
    }

    @Nullable
    String getLanguage() {
        return this.language;
    }

    @NotNull
    ColorMatrix getColorMatrix() {
        return this.colorMatrix;
    }

    /**
     * The lines that mean something. Upper and lower case have to be right.
     */
    private enum Key {

        WIDTH("PlayResX:"),
        HEIGHT("PlayResY:"),
        LAYOUT_WIDTH("LayoutResX:"),
        LAYOUT_HEIGHT("LayoutResY:"),
        /** The value doesn't matter, but a script with this line isn't one of those that {@link ScriptInfo#onEventFormatLine(StyleTable)} looks for. */
        TIMER("Timer:"),
        WRAP_STYLE("WrapStyle:"),
        SCALED_BORDER("ScaledBorderAndShadow:"),
        KERNING("Kerning:"),
        COLOR_MATRIX("YCbCr Matrix:"),
        LANGUAGE("Language:"),
        VERSION("ScriptType:"),
        /** A comment. */
        FFMPEG("; Script generated by FFmpeg/Lavc");

        private static final Key[] VALUES = values();

        private final byte[] name;

        Key(String name) {
            this.name = name.getBytes(StandardCharsets.US_ASCII);
        }

    }

}
