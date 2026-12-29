package de.keksuccino.persephone.rendering;

import de.keksuccino.persephone.math.MathUtils;
import de.keksuccino.persephone.rendering.pixel.PixelColors;
import net.minecraft.util.ARGB;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.awt.Color;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Objects;

/**
 * An immutable color with an alpha channel.
 *
 * <pre>{@code
 * DrawableColor color = DrawableColor.parse("#FF8800");
 * if (color != null) graphics.fill(x, y, x + width, y + height, color.withOpacity(0.5F).argb());
 * }</pre>
 *
 * <p>The static methods that take an ARGB integer do the same as the methods of the object, but without creating one, for code that runs very often.</p>
 *
 * <p>All results get rounded to the nearest value. The methods of {@link ARGB} round down instead, so their results can be a bit darker or more transparent.</p>
 *
 * @param argb the color in the format Minecraft draws with. Its highest 8 bits are the alpha channel, so {@code 0xFFFFFF} is an invisible white. Use {@link #ofRgb(int)} for integers without alpha.
 */
public record DrawableColor(int argb) {

    public static final DrawableColor TRANSPARENT = new DrawableColor(0x00000000);
    public static final DrawableColor WHITE = new DrawableColor(0xFFFFFFFF);
    public static final DrawableColor LIGHT_GRAY = new DrawableColor(0xFFC0C0C0);
    public static final DrawableColor GRAY = new DrawableColor(0xFF808080);
    public static final DrawableColor DARK_GRAY = new DrawableColor(0xFF404040);
    public static final DrawableColor BLACK = new DrawableColor(0xFF000000);
    public static final DrawableColor RED = new DrawableColor(0xFFFF0000);
    public static final DrawableColor ORANGE = new DrawableColor(0xFFFFA500);
    public static final DrawableColor YELLOW = new DrawableColor(0xFFFFFF00);
    public static final DrawableColor GREEN = new DrawableColor(0xFF00FF00);
    public static final DrawableColor CYAN = new DrawableColor(0xFF00FFFF);
    public static final DrawableColor BLUE = new DrawableColor(0xFF0000FF);
    public static final DrawableColor MAGENTA = new DrawableColor(0xFFFF00FF);

    private static final HexFormat HEX_FORMAT = HexFormat.of().withUpperCase();
    /** On a color with this {@link #luminance()}, black and white text have the same contrast ratio, as defined by the WCAG. */
    private static final float EQUAL_CONTRAST_LUMINANCE = 0.1791F;

    /**
     * Creates a color from an ARGB integer, for example {@code 0xFFFF8800} for an opaque orange. The highest 8 bits are the alpha channel, so integers without them, like {@code 0xFF8800}, are
     * invisible. Use {@link #ofRgb(int)} for those.
     */
    @NotNull
    public static DrawableColor of(int argb) {
        return new DrawableColor(argb);
    }

    /**
     * Creates an opaque color from an integer without alpha, for example {@code 0xFF8800}. If the integer has an alpha channel, it gets ignored.
     */
    @NotNull
    public static DrawableColor ofRgb(int rgb) {
        return new DrawableColor(ARGB.opaque(rgb));
    }

    /**
     * Channels go from 0 to 255. Values outside of that get moved into the range.
     */
    @NotNull
    public static DrawableColor of(int red, int green, int blue) {
        return of(red, green, blue, 255);
    }

    /**
     * Channels go from 0 to 255. Values outside of that get moved into the range.
     */
    @NotNull
    public static DrawableColor of(int red, int green, int blue, int alpha) {
        return new DrawableColor(ARGB.color(clampChannel(alpha), clampChannel(red), clampChannel(green), clampChannel(blue)));
    }

    /**
     * Channels go from 0 to 1. Values outside of that get moved into the range.
     */
    @NotNull
    public static DrawableColor ofFloats(float red, float green, float blue, float alpha) {
        return new DrawableColor(ARGB.color(toChannel(alpha), toChannel(red), toChannel(green), toChannel(blue)));
    }

    @NotNull
    public static DrawableColor of(@NotNull Color color) {
        return new DrawableColor(color.getRGB());
    }

    /**
     * All values go from 0 to 1. The hue is a circle, so 1.25 is the same as 0.25.
     *
     * <p>The {@link #hue()}, {@link #saturation()} and {@link #brightness()} of a color always give exactly the same color again.</p>
     */
    @NotNull
    public static DrawableColor ofHsb(float hue, float saturation, float brightness) {
        return new DrawableColor(hsbToArgb(hue, saturation, brightness, 255));
    }

    /**
     * Same as {@link #ofHsb(float, float, float)}, but with an alpha channel, which goes from 0 to 1 as well.
     */
    @NotNull
    public static DrawableColor ofHsb(float hue, float saturation, float brightness, float alpha) {
        return new DrawableColor(hsbToArgb(hue, saturation, brightness, toChannel(alpha)));
    }

    /**
     * Understands {@code #RRGGBB}, {@code #RRGGBBAA}, {@code #RGB}, {@code #RGBA} and all color names of CSS, like {@code red}, {@code hotpink} or {@code transparent}.
     * The {@code #} at the start is optional, and upper case, spaces around the text and spaces between hex digits don't matter.
     *
     * <p>Some names of CSS are other colors than the constants of this class, for example {@code green} is a dark green.</p>
     *
     * @return NULL if the text is no color
     */
    @Nullable
    public static DrawableColor parse(@NotNull String text) {
        String color = text.strip();
        if (color.startsWith("#")) return parseHex(color, 1);
        DrawableColor named = CssColorNames.get(color.toLowerCase(Locale.ROOT));
        return (named != null) ? named : parseHex(color, 0);
    }

    /**
     * Same as {@link #parse(String)}, but returns the fallback if the text is no color.
     */
    @NotNull
    public static DrawableColor parse(@NotNull String text, @NotNull DrawableColor fallback) {
        DrawableColor color = parse(text);
        return (color != null) ? color : Objects.requireNonNull(fallback);
    }

    @Nullable
    private static DrawableColor parseHex(@NotNull String text, int start) {
        int hex = 0;
        int count = 0;
        for (int i = start; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isWhitespace(c)) continue;
            if ((count == 8) || !HexFormat.isHexDigit(c)) return null;
            hex = (hex << 4) | HexFormat.fromHexDigit(c);
            count++;
        }
        return switch (count) {
            case 3 -> of(((hex >> 8) & 0xF) * 17, ((hex >> 4) & 0xF) * 17, (hex & 0xF) * 17);
            case 4 -> of(((hex >> 12) & 0xF) * 17, ((hex >> 8) & 0xF) * 17, ((hex >> 4) & 0xF) * 17, (hex & 0xF) * 17);
            case 6 -> ofRgb(hex);
            // The text has the alpha channel at its end, the integer at its start
            case 8 -> new DrawableColor(Integer.rotateRight(hex, 8));
            default -> null;
        };
    }

    public int red() {
        return ARGB.red(this.argb);
    }

    public int green() {
        return ARGB.green(this.argb);
    }

    public int blue() {
        return ARGB.blue(this.argb);
    }

    public int alpha() {
        return ARGB.alpha(this.argb);
    }

    /** From 0 to 1, like shaders need it. */
    public float redFloat() {
        return this.red() / 255.0F;
    }

    /** From 0 to 1, like shaders need it. */
    public float greenFloat() {
        return this.green() / 255.0F;
    }

    /** From 0 to 1, like shaders need it. */
    public float blueFloat() {
        return this.blue() / 255.0F;
    }

    /** From 0 to 1, like shaders need it. */
    public float alphaFloat() {
        return this.alpha() / 255.0F;
    }

    /** From 0 to 1, without reaching 1. Colors without saturation have the hue 0. */
    public float hue() {
        int red = this.red();
        int green = this.green();
        int blue = this.blue();
        int max = Math.max(red, Math.max(green, blue));
        float range = max - Math.min(red, Math.min(green, blue));
        if (range == 0.0F) return 0.0F;
        float sector;
        if (max == red) {
            sector = (green - blue) / range;
        } else if (max == green) {
            sector = 2.0F + ((blue - red) / range);
        } else {
            sector = 4.0F + ((red - green) / range);
        }
        return ((sector < 0.0F) ? (sector + 6.0F) : sector) / 6.0F;
    }

    /** From 0 to 1. */
    public float saturation() {
        int max = Math.max(this.red(), Math.max(this.green(), this.blue()));
        int min = Math.min(this.red(), Math.min(this.green(), this.blue()));
        return (max == 0) ? 0.0F : ((max - min) / (float)max);
    }

    /** From 0 to 1. */
    public float brightness() {
        return Math.max(this.red(), Math.max(this.green(), this.blue())) / 255.0F;
    }

    /**
     * How bright the color looks to the human eye, from 0 (black) to 1 (white). Unlike {@link #brightness()}, this is much higher for yellow than for blue.
     * Ignores the alpha channel.
     */
    public float luminance() {
        return (0.2126F * ARGB.srgbToLinearChannel(this.red())) + (0.7152F * ARGB.srgbToLinearChannel(this.green())) + (0.0722F * ARGB.srgbToLinearChannel(this.blue()));
    }

    /**
     * If white text is easier to read on this color than black text. Ignores the alpha channel, so if this color is transparent, {@link #overlay(DrawableColor)} it on its background first.
     */
    public boolean isDark() {
        return this.luminance() < EQUAL_CONTRAST_LUMINANCE;
    }

    public boolean isOpaque() {
        return this.alpha() == 255;
    }

    public boolean isInvisible() {
        return this.alpha() == 0;
    }

    /**
     * Replaces the alpha channel.
     *
     * @param alpha from 0 to 255
     */
    @NotNull
    public DrawableColor withAlpha(int alpha) {
        return this.replaceBy(withAlpha(this.argb, alpha));
    }

    /**
     * Replaces the alpha channel.
     *
     * @param opacity from 0 to 1
     */
    @NotNull
    public DrawableColor withOpacity(float opacity) {
        return this.replaceBy(withOpacity(this.argb, opacity));
    }

    /**
     * Makes the color more transparent, but keeps the transparency it already has.
     *
     * @param opacity from 0 to 1
     */
    @NotNull
    public DrawableColor multiplyOpacity(float opacity) {
        return this.replaceBy(multiplyOpacity(this.argb, opacity));
    }

    /**
     * Replaces the hue and keeps everything else. Colors without saturation, like gray, look the same in every hue.
     *
     * @param hue from 0 to 1, see {@link #ofHsb(float, float, float)}
     */
    @NotNull
    public DrawableColor withHue(float hue) {
        return this.replaceBy(hsbToArgb(hue, this.saturation(), this.brightness(), this.alpha()));
    }

    /**
     * Replaces the saturation and keeps everything else. Colors without saturation, like gray, have the hue 0, so they become red.
     *
     * @param saturation from 0 to 1
     */
    @NotNull
    public DrawableColor withSaturation(float saturation) {
        return this.replaceBy(hsbToArgb(this.hue(), saturation, this.brightness(), this.alpha()));
    }

    /**
     * Replaces the brightness and keeps everything else. Black has no hue and no saturation, so it becomes gray.
     *
     * @param brightness from 0 to 1
     */
    @NotNull
    public DrawableColor withBrightness(float brightness) {
        return this.replaceBy(hsbToArgb(this.hue(), this.saturation(), brightness, this.alpha()));
    }

    /**
     * Multiplies all channels, which is how a texture gets tinted.
     */
    @NotNull
    public DrawableColor multiply(@NotNull DrawableColor other) {
        return this.replaceBy(ARGB.color(multiplyChannels(this.alpha(), other.alpha()), multiplyChannels(this.red(), other.red()), multiplyChannels(this.green(), other.green()), multiplyChannels(this.blue(), other.blue())));
    }

    /**
     * Mixes the color with another one. The more transparent one of them is, the less it changes the look of the result, so blending with {@link #TRANSPARENT} only fades the color out.
     *
     * @param progress 0 is this color, 1 is the other one
     */
    @NotNull
    public DrawableColor blend(@NotNull DrawableColor other, float progress) {
        return this.replaceBy(blend(this.argb, other.argb, progress));
    }

    /**
     * Draws the other color over this one, so a transparent color on top only covers a part of this one.
     */
    @NotNull
    public DrawableColor overlay(@NotNull DrawableColor top) {
        return this.replaceBy(PixelColors.blendOver(this.argb, top.argb));
    }

    /**
     * The color as {@code #RRGGBBAA}, which {@link #parse(String)} turns back into exactly the same color. Minecraft can't read this format, use {@link #toRgbHex()} for it.
     */
    @NotNull
    public String toHex() {
        return "#" + HEX_FORMAT.toHexDigits(Integer.rotateLeft(this.argb, 8));
    }

    /**
     * The color as {@code #RRGGBB}, without its alpha channel. This is the format of colors in Minecraft's text components.
     */
    @NotNull
    public String toRgbHex() {
        return "#" + HEX_FORMAT.toHexDigits(this.argb, 6);
    }

    @NotNull
    public Color toAwtColor() {
        return new Color(this.argb, true);
    }

    @Override
    @NotNull
    public String toString() {
        return this.toHex();
    }

    /**
     * Replaces the alpha channel of the ARGB color.
     *
     * @param alpha from 0 to 255
     */
    public static int withAlpha(int argb, int alpha) {
        return (argb & 0x00FFFFFF) | (clampChannel(alpha) << 24);
    }

    /**
     * Replaces the alpha channel of the ARGB color.
     *
     * @param opacity from 0 to 1
     */
    public static int withOpacity(int argb, float opacity) {
        return (argb & 0x00FFFFFF) | (toChannel(opacity) << 24);
    }

    /**
     * Makes the ARGB color more transparent, but keeps the transparency it already has.
     *
     * @param opacity from 0 to 1
     */
    public static int multiplyOpacity(int argb, float opacity) {
        return (argb & 0x00FFFFFF) | (Math.round((argb >>> 24) * MathUtils.clamp01(opacity)) << 24);
    }

    /**
     * Mixes two ARGB colors. The more transparent one of them is, the less it changes the look of the result.
     *
     * @param progress 0 is the first color, 1 is the second one
     */
    public static int blend(int fromArgb, int toArgb, float progress) {
        // Written this way, it also catches NaN
        if (!(progress > 0.0F)) return fromArgb;
        if (progress >= 1.0F) return toArgb;
        int fromAlpha = ARGB.alpha(fromArgb);
        int toAlpha = ARGB.alpha(toArgb);
        float alpha = MathUtils.lerp((float)fromAlpha, (float)toAlpha, progress);
        // How much of the visible color comes from the second one. Without this, the invisible black of TRANSPARENT would make everything darker that fades to it.
        float weight = (fromAlpha == toAlpha) ? progress : ((toAlpha * progress) / alpha);
        return ARGB.color(Math.round(alpha), blendChannels(ARGB.red(fromArgb), ARGB.red(toArgb), weight), blendChannels(ARGB.green(fromArgb), ARGB.green(toArgb), weight), blendChannels(ARGB.blue(fromArgb), ARGB.blue(toArgb), weight));
    }

    @NotNull
    private DrawableColor replaceBy(int argb) {
        return (argb == this.argb) ? this : new DrawableColor(argb);
    }

    private static int hsbToArgb(float hue, float saturation, float brightness, int alpha) {
        float finiteHue = MathUtils.finiteOr(hue, 0.0F);
        // From 0 to 6. Tiny negative hues reach exactly 6, because floats can't store numbers that are so close to it.
        float sector = (finiteHue - (float)Math.floor(finiteHue)) * 6.0F;
        float max = MathUtils.clamp01(brightness);
        float range = max * MathUtils.clamp01(saturation);
        return ARGB.color(alpha, hsbToChannel(sector + 5.0F, max, range), hsbToChannel(sector + 3.0F, max, range), hsbToChannel(sector + 1.0F, max, range));
    }

    /**
     * All channels follow the same curve around the color circle, only shifted: two sectors at the minimum, one going up, two at the maximum and one going down.
     */
    private static int hsbToChannel(float shiftedSector, float max, float range) {
        float position = shiftedSector % 6.0F;
        return toChannel(max - (range * MathUtils.clamp01(Math.min(position, 4.0F - position))));
    }

    private static int multiplyChannels(int first, int second) {
        return ((first * second) + 127) / 255;
    }

    private static int blendChannels(int from, int to, float progress) {
        return Math.round(MathUtils.lerp((float)from, (float)to, progress));
    }

    private static int clampChannel(int value) {
        return MathUtils.clamp(value, 0, 255);
    }

    private static int toChannel(float value) {
        return Math.round(MathUtils.clamp01(value) * 255.0F);
    }

}
