package de.keksuccino.persephone.media.subtitle.vtt.css;

import de.keksuccino.persephone.media.subtitle.font.SubtitleFonts;
import de.keksuccino.persephone.media.subtitle.vtt.css.CssToken.Type;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;

/**
 * Reads the values of all {@link StyleProperty}s. Every method returns NULL if the value is wrong.
 */
final class PropertyValues {

    /** The font for {@code sans-serif}, and for all general names that no computer has a fixed font for. */
    static final String DEFAULT_FAMILY = SubtitleFonts.ofOptions("Noto Sans");
    /** The size of every keyword relative to {@code medium} (CSS Fonts Module Level 4, section 2.5.1). */
    private static final List<String> SIZE_KEYWORDS = List.of("xx-small", "x-small", "small", "medium", "large", "x-large", "xx-large", "xxx-large");
    private static final double[] KEYWORD_SIZES = {3.0 / 5.0, 3.0 / 4.0, 8.0 / 9.0, 1.0, 6.0 / 5.0, 3.0 / 2.0, 2.0, 3.0};
    /** What {@code larger} does. */
    private static final double SIZE_STEP = 1.2;
    /** More fonts and shadows than that don't make sense. */
    private static final int MAX_LIST_SIZE = 32;

    private PropertyValues() {
    }

    /**
     * The next word in lower case.
     *
     * @return Empty if it's something else.
     */
    @NotNull
    private static String readWord(@NotNull TokenReader tokens) {
        CssToken token = tokens.nextAfterSpaces();
        return token.is(Type.WORD) ? token.text().toLowerCase(Locale.ROOT) : "";
    }

    @Nullable
    static StyleChange parseColor(@NotNull TokenReader tokens) {
        CssColor color = ColorParser.parse(tokens);
        if (color == null) return null;
        // The color of the text can't refer to itself, so it's the one of the parent
        return (style, context) -> style.color = color.resolve(context.parent().color);
    }

    @Nullable
    static StyleChange parseColor(@NotNull TokenReader tokens, @NotNull BiConsumer<CueStyle, CssColor> setter) {
        CssColor color = ColorParser.parse(tokens);
        return (color == null) ? null : ((style, context) -> setter.accept(style, color));
    }

    @Nullable
    static StyleChange parseVisibility(@NotNull TokenReader tokens) {
        return switch (readWord(tokens)) {
            case "visible" -> (style, context) -> style.visible = true;
            case "hidden", "collapse" -> (style, context) -> style.visible = false;
            default -> null;
        };
    }

    /**
     * Reads a list of names. Without quotes, a name can have several words.
     */
    @Nullable
    static StyleChange parseFontFamily(@NotNull TokenReader tokens) {
        List<String> families = new ArrayList<>(2);
        while (true) {
            CssToken token = tokens.nextAfterSpaces();
            if (token.is(Type.STRING)) {
                addFamily(families, token.text());
            } else if (token.is(Type.WORD)) {
                StringBuilder name = new StringBuilder(token.text());
                tokens.skipSpaces();
                while (tokens.peek().is(Type.WORD)) {
                    name.append(' ').append(tokens.next().text());
                    tokens.skipSpaces();
                }
                addFamily(families, getGeneralFamily(name.toString()));
            } else {
                return null;
            }
            tokens.skipSpaces();
            if (!tokens.peek().is(Type.COMMA)) break;
            tokens.next();
        }
        if (families.isEmpty()) families.add(DEFAULT_FAMILY);
        List<String> result = List.copyOf(families);
        return (style, context) -> style.fontFamilies = result;
    }

    /**
     * An "@" at the start would mean vertical text to the fonts, but it's only a name here.
     */
    private static void addFamily(@NotNull List<String> families, @NotNull String name) {
        if (!name.isBlank() && !name.startsWith("@") && (families.size() < MAX_LIST_SIZE)) families.add(name.trim());
    }

    /**
     * Turns names like {@code sans-serif}, which stand for any font of a kind, into the name of a font. The ones that aren't here are found by {@link de.keksuccino.persephone.media.subtitle.font.SubtitleFonts}.
     */
    @NotNull
    private static String getGeneralFamily(@NotNull String name) {
        return switch (name.toLowerCase(Locale.ROOT)) {
            case "sans-serif", "system-ui", "ui-sans-serif", "ui-rounded", "cursive", "fantasy", "math", "emoji", "fangsong" -> DEFAULT_FAMILY;
            case "ui-serif" -> "serif";
            case "ui-monospace" -> "monospace";
            default -> name;
        };
    }

    @Nullable
    static StyleChange parseFontSize(@NotNull TokenReader tokens) {
        CssLength length = LengthParser.parse(tokens, true, false);
        // Everything is relative to the font around the element, not to its own one
        if (length != null) return (style, context) -> style.fontSize = length.toPixels(new CssLength.Context(context.viewport(), context.parent().fontSize, context.parent().fontSize));
        String word = readWord(tokens);
        if (word.equals("larger")) return (style, context) -> style.fontSize = context.parent().fontSize * SIZE_STEP;
        if (word.equals("smaller")) return (style, context) -> style.fontSize = context.parent().fontSize / SIZE_STEP;
        int keyword = SIZE_KEYWORDS.indexOf(word);
        if (keyword < 0) return null;
        return (style, context) -> style.fontSize = CssLength.MEDIUM_FONT_SIZE * KEYWORD_SIZES[keyword] * context.viewport().getPixelScale();
    }

    @Nullable
    static StyleChange parseFontWeight(@NotNull TokenReader tokens) {
        CssToken token = tokens.nextAfterSpaces();
        if (token.is(Type.NUMBER)) {
            int weight = (int) Math.round(token.number());
            return ((token.number() >= 1.0) && (token.number() <= 1000.0)) ? ((style, context) -> style.fontWeight = weight) : null;
        }
        if (token.isWord("normal")) return (style, context) -> style.fontWeight = 400;
        if (token.isWord("bold")) return (style, context) -> style.fontWeight = 700;
        if (token.isWord("bolder")) return (style, context) -> style.fontWeight = getBolderWeight(context.parent().fontWeight);
        if (token.isWord("lighter")) return (style, context) -> style.fontWeight = getLighterWeight(context.parent().fontWeight);
        return null;
    }

    /**
     * The table of CSS Fonts Module Level 4, section 2.2.1.
     */
    private static int getBolderWeight(int weight) {
        return (weight < 350) ? 400 : ((weight < 550) ? 700 : Math.max(weight, 900));
    }

    private static int getLighterWeight(int weight) {
        return (weight < 100) ? weight : ((weight < 550) ? 100 : ((weight < 750) ? 400 : 700));
    }

    @Nullable
    static StyleChange parseFontStyle(@NotNull TokenReader tokens) {
        switch (readWord(tokens)) {
            case "normal" -> {
                return (style, context) -> style.italic = false;
            }
            case "italic" -> {
                return (style, context) -> style.italic = true;
            }
            case "oblique" -> {
                tokens.skipSpaces();
                // The angle is optional. Fonts only have one, so it doesn't matter
                if (tokens.peek().is(Type.DIMENSION) && tokens.peek().text().matches("(?i)deg|grad|rad|turn")) tokens.next();
                return (style, context) -> style.italic = true;
            }
            default -> {
                return null;
            }
        }
    }

    @Nullable
    static StyleChange parseLineHeight(@NotNull TokenReader tokens) {
        CssToken token = tokens.nextAfterSpaces();
        if (token.isWord("normal")) return (style, context) -> setLineHeight(style, Double.NaN, false);
        if (token.is(Type.NUMBER)) return (token.number() >= 0.0) ? ((style, context) -> setLineHeight(style, token.number(), true)) : null;
        tokens.setPosition(tokens.getPosition() - (token.is(Type.END) ? 0 : 1));
        CssLength length = LengthParser.parse(tokens, true, false);
        return (length == null) ? null : ((style, context) -> setLineHeight(style, context.toPixels(length), false));
    }

    private static void setLineHeight(@NotNull CueStyle style, double lineHeight, boolean factor) {
        style.lineHeight = lineHeight;
        style.lineHeightIsFactor = factor;
    }

    @Nullable
    static StyleChange parseWhiteSpace(@NotNull TokenReader tokens) {
        WhiteSpace whiteSpace = switch (readWord(tokens)) {
            case "normal" -> WhiteSpace.NORMAL;
            case "nowrap" -> WhiteSpace.NOWRAP;
            case "pre" -> WhiteSpace.PRE;
            case "pre-wrap" -> WhiteSpace.PRE_WRAP;
            case "pre-line" -> WhiteSpace.PRE_LINE;
            case "break-spaces" -> WhiteSpace.BREAK_SPACES;
            default -> null;
        };
        return (whiteSpace == null) ? null : ((style, context) -> style.whiteSpace = whiteSpace);
    }

    /**
     * Reads a list of shadows. Each one has two or three lengths, and maybe a color in front of or behind them.
     */
    @Nullable
    static StyleChange parseTextShadow(@NotNull TokenReader tokens) {
        tokens.skipSpaces();
        if (tokens.peek().isWord("none")) {
            tokens.next();
            return (style, context) -> style.shadows = List.of();
        }
        List<StyleChange> shadows = new ArrayList<>(2);
        while (true) {
            CssColor before = ColorParser.parse(tokens);
            CssLength x = LengthParser.parse(tokens, false, true);
            CssLength y = LengthParser.parse(tokens, false, true);
            if ((x == null) || (y == null)) return null;
            CssLength blur = LengthParser.parse(tokens, false, false);
            CssColor behind = ColorParser.parse(tokens);
            if ((before != null) && (behind != null)) return null;
            CssColor color = (before != null) ? before : ((behind != null) ? behind : CssColor.CURRENT);
            if (shadows.size() < MAX_LIST_SIZE) shadows.add((style, context) -> style.shadows.add(new TextShadow(context.toPixels(x), context.toPixels(y), (blur != null) ? context.toPixels(blur) : 0.0, color)));
            tokens.skipSpaces();
            if (!tokens.peek().is(Type.COMMA)) break;
            tokens.next();
        }
        return (style, context) -> {
            style.shadows = new ArrayList<>(shadows.size());
            for (StyleChange shadow : shadows) shadow.apply(style, context);
        };
    }

    /**
     * The second word only says what happens to letters and signs of the same text, so it doesn't matter here.
     */
    @Nullable
    static StyleChange parseRubyPosition(@NotNull TokenReader tokens) {
        String word = readWord(tokens);
        if (word.equals("alternate")) {
            tokens.skipSpaces();
            if (tokens.isAtEnd()) return (style, context) -> style.rubyOver = true;
            word = readWord(tokens);
        } else {
            tokens.skipSpaces();
            if (tokens.peek().isWord("alternate")) tokens.next();
        }
        return switch (word) {
            case "over" -> (style, context) -> style.rubyOver = true;
            case "under" -> (style, context) -> style.rubyOver = false;
            default -> null;
        };
    }

    @Nullable
    static StyleChange parseTextCombineUpright(@NotNull TokenReader tokens) {
        return switch (readWord(tokens)) {
            case "none" -> (style, context) -> style.combinesUpright = false;
            case "all" -> (style, context) -> style.combinesUpright = true;
            default -> null;
        };
    }

    @Nullable
    static StyleChange parseOpacity(@NotNull TokenReader tokens) {
        CssToken token = tokens.nextAfterSpaces();
        if (!token.is(Type.NUMBER) && !token.is(Type.PERCENTAGE)) return null;
        double opacity = Math.max(0.0, Math.min(1.0, token.is(Type.PERCENTAGE) ? (token.number() / 100.0) : token.number()));
        return (style, context) -> style.opacity = opacity;
    }

    /**
     * Reads {@code none}, or any of the lines in any order.
     */
    @Nullable
    static StyleChange parseDecorationLine(@NotNull TokenReader tokens) {
        int lines = 0;
        boolean found = false;
        while (true) {
            tokens.skipSpaces();
            CssToken token = tokens.peek();
            int line = 0;
            if (token.isWord("underline")) line = CueStyle.UNDERLINE;
            if (token.isWord("overline")) line = CueStyle.OVERLINE;
            if (token.isWord("line-through")) line = CueStyle.LINE_THROUGH;
            // Blinking text is valid, but it doesn't have to blink
            boolean other = token.isWord("blink") || (!found && token.isWord("none"));
            if (((line == 0) && !other) || ((lines & line) != 0)) break;
            lines |= line;
            found = true;
            tokens.next();
            if (token.isWord("none")) break;
        }
        int result = lines;
        return found ? ((style, context) -> style.decorationLines = result) : null;
    }

    @Nullable
    private static LineStyle toLineStyle(@NotNull String word) {
        return switch (word) {
            case "solid" -> LineStyle.SOLID;
            case "double" -> LineStyle.DOUBLE;
            case "dotted" -> LineStyle.DOTTED;
            case "dashed" -> LineStyle.DASHED;
            default -> null;
        };
    }

    @Nullable
    static StyleChange parseDecorationStyle(@NotNull TokenReader tokens) {
        String word = readWord(tokens);
        LineStyle lineStyle = word.equals("wavy") ? LineStyle.WAVY : toLineStyle(word);
        return (lineStyle == null) ? null : ((style, context) -> style.decorationStyle = lineStyle);
    }

    @Nullable
    static StyleChange parseDecorationThickness(@NotNull TokenReader tokens) {
        CssLength length = LengthParser.parse(tokens, true, true);
        if (length != null) return (style, context) -> style.decorationThickness = Math.max(0.0, context.toPixels(length));
        String word = readWord(tokens);
        return (word.equals("auto") || word.equals("from-font")) ? ((style, context) -> style.decorationThickness = Double.NaN) : null;
    }

    @Nullable
    static StyleChange parseOutlineColor(@NotNull TokenReader tokens) {
        tokens.skipSpaces();
        if (tokens.peek().isWord("auto") || tokens.peek().isWord("invert")) {
            tokens.next();
            return (style, context) -> style.outlineColor = CssColor.CURRENT;
        }
        return parseColor(tokens, (style, color) -> style.outlineColor = color);
    }

    /**
     * The styles that look like something is carved into the page become a normal line.
     */
    @Nullable
    static StyleChange parseOutlineStyle(@NotNull TokenReader tokens) {
        String word = readWord(tokens);
        LineStyle lineStyle = switch (word) {
            case "none" -> LineStyle.NONE;
            case "auto", "groove", "ridge", "inset", "outset" -> LineStyle.SOLID;
            default -> toLineStyle(word);
        };
        return (lineStyle == null) ? null : ((style, context) -> style.outlineStyle = lineStyle);
    }

    @Nullable
    static StyleChange parseOutlineWidth(@NotNull TokenReader tokens) {
        CssLength length = LengthParser.parse(tokens, false, false);
        if (length == null) {
            length = switch (readWord(tokens)) {
                case "thin" -> LengthParser.ofPixels(1.0);
                case "medium" -> LengthParser.ofPixels(3.0);
                case "thick" -> LengthParser.ofPixels(5.0);
                default -> null;
            };
        }
        CssLength width = length;
        return (width == null) ? null : ((style, context) -> style.outlineWidth = context.toPixels(width));
    }

    @Nullable
    static StyleChange parseOutlineOffset(@NotNull TokenReader tokens) {
        CssLength length = LengthParser.parse(tokens, false, true);
        return (length == null) ? null : ((style, context) -> style.outlineOffset = context.toPixels(length));
    }

}
