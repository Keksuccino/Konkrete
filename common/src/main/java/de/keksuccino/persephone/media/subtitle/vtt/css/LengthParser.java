package de.keksuccino.persephone.media.subtitle.vtt.css;

import de.keksuccino.persephone.media.subtitle.vtt.css.CssToken.Type;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Reads lengths like {@code 1.5em}, {@code 5vh} and {@code calc(1em + 2px)} (CSS Values and Units Module Level 4).
 */
final class LengthParser {

    /** How deep brackets can be inside of each other. */
    private static final int MAX_DEPTH = 16;
    /** How many numbers a calculation can have. Every operator calls the one before it, and that must not go too deep. */
    private static final int MAX_VALUES = 100;

    private final boolean percentages;
    private int depth;
    private int valueCount;

    /**
     * @param percentages If percentages count as lengths.
     */
    private LengthParser(boolean percentages) {
        this.percentages = percentages;
    }

    /**
     * @param percentages If percentages count as lengths.
     * @param negative If the length can be negative. The result of a calculation gets cut to 0 otherwise.
     * @return NULL if it isn't a length. Then the position of the reader doesn't change.
     */
    @Nullable
    static CssLength parse(@NotNull TokenReader tokens, boolean percentages, boolean negative) {
        tokens.skipSpaces();
        int start = tokens.getPosition();
        CssToken token = tokens.next();
        LengthParser parser = new LengthParser(percentages);
        CssLength length = null;
        if (token.is(Type.FUNCTION)) {
            Value value = parser.parseFunction(token.text().toLowerCase(Locale.ROOT), tokens.readBlock(token));
            if ((value != null) && value.isLength) length = negative ? value.amount : (context -> Math.max(0.0, value.amount.toPixels(context)));
        } else if (negative || (token.number() >= 0.0)) {
            // A 0 doesn't need a unit
            length = (token.is(Type.NUMBER) && (token.number() == 0.0)) ? CssLength.ZERO : parser.parseSingle(token);
        }
        if (length == null) tokens.setPosition(start);
        return length;
    }

    /**
     * Turns a number with a unit into a length.
     */
    @Nullable
    private CssLength parseSingle(@NotNull CssToken token) {
        double number = token.number();
        if (token.is(Type.PERCENTAGE)) return this.percentages ? (context -> (number * context.percentBase()) / 100.0) : null;
        if (!token.is(Type.DIMENSION)) return null;
        return switch (token.text().toLowerCase(Locale.ROOT)) {
            case "em" -> context -> number * context.fontSize();
            // The usual sizes of a letter and a digit, as long as nobody measures them
            case "ex", "ch" -> context -> number * context.fontSize() * 0.5;
            case "ic" -> context -> number * context.fontSize();
            case "rem" -> ofPixels(number * CssLength.MEDIUM_FONT_SIZE);
            case "px" -> ofPixels(number);
            case "in" -> ofPixels(number * 96.0);
            case "cm" -> ofPixels((number * 96.0) / 2.54);
            case "mm" -> ofPixels((number * 96.0) / 25.4);
            case "q" -> ofPixels((number * 96.0) / 101.6);
            case "pt" -> ofPixels((number * 96.0) / 72.0);
            case "pc" -> ofPixels(number * 16.0);
            case "vw", "vi", "svw", "lvw", "dvw", "svi", "lvi", "dvi" -> context -> (number * context.viewport().width()) / 100.0;
            case "vh", "vb", "svh", "lvh", "dvh", "svb", "lvb", "dvb" -> context -> (number * context.viewport().height()) / 100.0;
            case "vmin", "svmin", "lvmin", "dvmin" -> context -> (number * Math.min(context.viewport().width(), context.viewport().height())) / 100.0;
            case "vmax", "svmax", "lvmax", "dvmax" -> context -> (number * Math.max(context.viewport().width(), context.viewport().height())) / 100.0;
            default -> null;
        };
    }

    @NotNull
    static CssLength ofPixels(double pixels) {
        return context -> pixels * context.viewport().getPixelScale();
    }

    @Nullable
    private Value parseFunction(@NotNull String name, @NotNull TokenReader tokens) {
        if (name.equals("calc")) return this.parseCalculation(tokens);
        if (!name.equals("min") && !name.equals("max") && !name.equals("clamp")) return null;
        List<Value> values = new ArrayList<>(3);
        while (true) {
            Value value = this.parseCalculation(tokens.readUntil(Type.COMMA));
            if ((value == null) || (!values.isEmpty() && (value.isLength != values.get(0).isLength))) return null;
            values.add(value);
            if (tokens.isAtEnd()) break;
            tokens.next();
        }
        if (name.equals("clamp")) {
            if (values.size() != 3) return null;
            CssLength low = values.get(0).amount;
            CssLength amount = values.get(1).amount;
            CssLength high = values.get(2).amount;
            return new Value(context -> Math.max(low.toPixels(context), Math.min(amount.toPixels(context), high.toPixels(context))), values.get(0).isLength);
        }
        boolean smallest = name.equals("min");
        CssLength result = values.get(0).amount;
        for (int i = 1; i < values.size(); i++) {
            CssLength first = result;
            CssLength second = values.get(i).amount;
            result = smallest ? (context -> Math.min(first.toPixels(context), second.toPixels(context))) : (context -> Math.max(first.toPixels(context), second.toPixels(context)));
        }
        return new Value(result, values.get(0).isLength);
    }

    /**
     * Reads sums of products, with everything up to the end of the reader.
     */
    @Nullable
    private Value parseCalculation(@NotNull TokenReader tokens) {
        if (this.depth == MAX_DEPTH) return null;
        this.depth++;
        Value sum = this.parseProduct(tokens);
        while ((sum != null) && !tokens.isFinished()) {
            CssToken operator = tokens.next();
            boolean plus = operator.isDelimiter('+');
            // Without the spaces, the sign would belong to the number
            if ((!plus && !operator.isDelimiter('-')) || !tokens.peek().is(Type.SPACE)) return null;
            Value next = this.parseProduct(tokens);
            if ((next == null) || (next.isLength != sum.isLength)) return null;
            CssLength first = sum.amount;
            CssLength second = next.amount;
            sum = new Value(plus ? (context -> first.toPixels(context) + second.toPixels(context)) : (context -> first.toPixels(context) - second.toPixels(context)), sum.isLength);
        }
        this.depth--;
        return sum;
    }

    /**
     * Two lengths can't get multiplied, and nothing can get divided by a length.
     */
    @Nullable
    private Value parseProduct(@NotNull TokenReader tokens) {
        Value product = this.parseValue(tokens);
        while (product != null) {
            tokens.skipSpaces();
            boolean times = tokens.peek().isDelimiter('*');
            if (!times && !tokens.peek().isDelimiter('/')) return product;
            tokens.next();
            Value next = this.parseValue(tokens);
            if ((next == null) || (next.isLength && (!times || product.isLength))) return null;
            CssLength first = product.amount;
            CssLength second = next.amount;
            product = new Value(times ? (context -> first.toPixels(context) * second.toPixels(context)) : (context -> divide(first.toPixels(context), second.toPixels(context))), product.isLength || next.isLength);
        }
        return null;
    }

    private static double divide(double first, double second) {
        return (second == 0.0) ? 0.0 : (first / second);
    }

    @Nullable
    private Value parseValue(@NotNull TokenReader tokens) {
        if (++this.valueCount > MAX_VALUES) return null;
        CssToken token = tokens.nextAfterSpaces();
        if (token.is(Type.NUMBER)) return new Value(context -> token.number(), false);
        if (token.is(Type.OPEN_ROUND)) return this.parseCalculation(tokens.readBlock(token));
        if (token.is(Type.FUNCTION)) return this.parseFunction(token.text().toLowerCase(Locale.ROOT), tokens.readBlock(token));
        CssLength length = this.parseSingle(token);
        return (length == null) ? null : new Value(length, true);
    }

    /**
     * A part of a calculation.
     *
     * @param isLength False for a number without a unit.
     */
    private record Value(@NotNull CssLength amount, boolean isLength) {
    }

}
