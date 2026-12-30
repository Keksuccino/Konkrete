package de.keksuccino.persephone.media.subtitle.vtt.css;

import de.keksuccino.persephone.media.subtitle.vtt.css.CssToken.Type;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Locale;

/**
 * Reads the colors of CSS Color Module Level 4: names, hexadecimal numbers, and the functions {@code rgb}, {@code hsl} and {@code hwb} with commas or spaces between their numbers.
 */
final class ColorParser {

    /** What a missing number ({@code none}) counts as. */
    private static final CssToken ZERO = new CssToken(Type.NUMBER, "", 0.0, true);

    private ColorParser() {
    }

    /**
     * @return NULL if it isn't a color. Then the position of the reader doesn't change.
     */
    @Nullable
    static CssColor parse(@NotNull TokenReader tokens) {
        tokens.skipSpaces();
        int start = tokens.getPosition();
        CssToken token = tokens.next();
        CssColor color = switch (token.type()) {
            case WORD -> parseName(token.text().toLowerCase(Locale.ROOT));
            case HASH -> parseHexadecimal(token.text());
            case FUNCTION -> parseFunction(token.text().toLowerCase(Locale.ROOT), tokens.readBlock(token));
            default -> null;
        };
        if (color == null) tokens.setPosition(start);
        return color;
    }

    @Nullable
    private static CssColor parseName(@NotNull String name) {
        if (name.equals("transparent")) return CssColor.TRANSPARENT;
        if (name.equals("currentcolor")) return CssColor.CURRENT;
        int color = ColorNames.find(name);
        return (color == ColorNames.NONE) ? null : CssColor.of(0xFF000000 | color);
    }

    /**
     * With 3 or 6 digits, or with 4 or 8 if the last ones are the alpha.
     */
    @Nullable
    private static CssColor parseHexadecimal(@NotNull String digits) {
        int length = digits.length();
        if ((length != 3) && (length != 4) && (length != 6) && (length != 8)) return null;
        int value = 0;
        for (int i = 0; i < length; i++) {
            int digit = (digits.charAt(i) < 0x80) ? Character.digit(digits.charAt(i), 16) : -1;
            if (digit < 0) return null;
            // Every digit counts twice in the short forms
            value = (length <= 4) ? ((value << 8) | (digit * 17)) : ((value << 4) | digit);
        }
        // The alpha comes last in the text
        return CssColor.of(((length == 4) || (length == 8)) ? Integer.rotateRight(value, 8) : (0xFF000000 | value));
    }

    @Nullable
    private static CssColor parseFunction(@NotNull String name, @NotNull TokenReader tokens) {
        boolean rgb = name.equals("rgb") || name.equals("rgba");
        boolean hsl = name.equals("hsl") || name.equals("hsla");
        if (!rgb && !hsl && !name.equals("hwb")) return null;
        CssToken[] numbers = new CssToken[3];
        boolean commas = false;
        for (int i = 0; i < 3; i++) {
            numbers[i] = readNumber(tokens);
            if (numbers[i] == null) return null;
            tokens.skipSpaces();
            boolean comma = tokens.peek().is(Type.COMMA);
            if (i == 0) commas = comma;
            if (i < 2) {
                if (comma != commas) return null;
                if (comma) tokens.next();
            }
        }
        double alpha = 1.0;
        if (!tokens.isFinished()) {
            CssToken separator = tokens.next();
            CssToken number = readNumber(tokens);
            if (!(commas ? separator.is(Type.COMMA) : separator.isDelimiter('/')) || (number == null) || number.is(Type.DIMENSION) || !tokens.isFinished()) return null;
            alpha = number.is(Type.PERCENTAGE) ? (number.number() / 100.0) : number.number();
        }
        if (rgb) {
            double[] channels = new double[3];
            for (int i = 0; i < 3; i++) {
                if (numbers[i].is(Type.DIMENSION)) return null;
                channels[i] = numbers[i].is(Type.PERCENTAGE) ? (numbers[i].number() / 100.0) : (numbers[i].number() / 255.0);
            }
            return combine(channels[0], channels[1], channels[2], alpha);
        }
        double hue = toTurns(numbers[0]);
        if (Double.isNaN(hue) || numbers[1].is(Type.DIMENSION) || numbers[2].is(Type.DIMENSION)) return null;
        double second = clamp(numbers[1].number() / 100.0);
        double third = clamp(numbers[2].number() / 100.0);
        return hsl ? fromHsl(hue, second, third, alpha) : fromHwb(hue, second, third, alpha);
    }

    /**
     * @return NULL if there is no number. An angle has a unit, and percentages count too.
     */
    @Nullable
    private static CssToken readNumber(@NotNull TokenReader tokens) {
        CssToken token = tokens.nextAfterSpaces();
        if (token.isWord("none")) return ZERO;
        return (token.is(Type.NUMBER) || token.is(Type.PERCENTAGE) || token.is(Type.DIMENSION)) ? token : null;
    }

    /**
     * @return NaN if it isn't an angle.
     */
    static double toTurns(@NotNull CssToken angle) {
        if (angle.is(Type.PERCENTAGE)) return Double.NaN;
        double turns = switch (angle.text().toLowerCase(Locale.ROOT)) {
            case "", "deg" -> angle.number() / 360.0;
            case "grad" -> angle.number() / 400.0;
            case "rad" -> angle.number() / (2.0 * Math.PI);
            case "turn" -> angle.number();
            default -> Double.NaN;
        };
        return turns - Math.floor(turns);
    }

    @NotNull
    private static CssColor fromHsl(double hue, double saturation, double lightness, double alpha) {
        double reach = saturation * Math.min(lightness, 1.0 - lightness);
        return combine(lightness - (reach * getHueWeight(hue, 0.0)), lightness - (reach * getHueWeight(hue, 8.0)), lightness - (reach * getHueWeight(hue, 4.0)), alpha);
    }

    /**
     * How much darker (1) or lighter (-1) a channel is for a hue.
     *
     * @param offset Of the channel on a circle with 12 steps.
     */
    private static double getHueWeight(double hue, double offset) {
        double step = (offset + (hue * 12.0)) % 12.0;
        return Math.max(-1.0, Math.min(Math.min(step - 3.0, 9.0 - step), 1.0));
    }

    @NotNull
    private static CssColor fromHwb(double hue, double white, double black, double alpha) {
        if ((white + black) >= 1.0) {
            double gray = white / (white + black);
            return combine(gray, gray, gray, alpha);
        }
        double range = 1.0 - white - black;
        return combine((getPureChannel(hue, 0.0) * range) + white, (getPureChannel(hue, 8.0) * range) + white, (getPureChannel(hue, 4.0) * range) + white, alpha);
    }

    /**
     * A channel of the color that has a hue and nothing of white or black.
     */
    private static double getPureChannel(double hue, double offset) {
        return 0.5 - (0.5 * getHueWeight(hue, offset));
    }

    /**
     * @param red From 0 to 1, like all others. What is outside of that gets cut.
     */
    @NotNull
    private static CssColor combine(double red, double green, double blue, double alpha) {
        return CssColor.of((toByte(alpha) << 24) | (toByte(red) << 16) | (toByte(green) << 8) | toByte(blue));
    }

    private static double clamp(double value) {
        return Math.max(0.0, Math.min(1.0, value));
    }

    private static int toByte(double value) {
        return (int) Math.round(clamp(value) * 255.0);
    }

}
