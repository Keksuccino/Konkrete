package de.keksuccino.persephone.media.subtitle.vtt.css;

import de.keksuccino.persephone.media.subtitle.vtt.css.CssToken.Type;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Reads the names that set several properties at once, like {@code font: italic bold 5vh/1.2 serif}. What a value doesn't mention gets its default.
 */
final class ShorthandParser {

    private static final List<StyleProperty> FONT = List.of(StyleProperty.FONT_STYLE, StyleProperty.FONT_WEIGHT, StyleProperty.FONT_SIZE, StyleProperty.LINE_HEIGHT, StyleProperty.FONT_FAMILY);
    private static final List<StyleProperty> BACKGROUND = List.of(StyleProperty.BACKGROUND_COLOR, StyleProperty.BACKGROUND_IMAGE);
    private static final List<StyleProperty> TEXT_DECORATION = List.of(StyleProperty.TEXT_DECORATION_LINE, StyleProperty.TEXT_DECORATION_STYLE, StyleProperty.TEXT_DECORATION_COLOR, StyleProperty.TEXT_DECORATION_THICKNESS);
    private static final List<StyleProperty> OUTLINE = List.of(StyleProperty.OUTLINE_COLOR, StyleProperty.OUTLINE_STYLE, StyleProperty.OUTLINE_WIDTH);
    /** Valid parts of a font that change nothing here: small capitals, and narrow or wide versions of a font. */
    private static final Set<String> IGNORED_FONT_WORDS = Set.of("normal", "small-caps", "ultra-condensed", "extra-condensed", "condensed", "semi-condensed", "semi-expanded", "expanded", "extra-expanded", "ultra-expanded");
    /** Valid parts of a background that only matter for images. */
    private static final Set<String> IGNORED_BACKGROUND_WORDS = Set.of("repeat", "repeat-x", "repeat-y", "no-repeat", "space", "round", "scroll", "fixed", "local", "top", "bottom", "left", "right", "center", "auto", "cover", "contain", "border-box", "padding-box", "content-box", "text");

    private ShorthandParser() {
    }

    /**
     * The properties that a name stands for.
     *
     * @param name In lower case.
     * @return NULL if it isn't such a name.
     */
    @Nullable
    static List<StyleProperty> getProperties(@NotNull String name) {
        return switch (name) {
            case "font" -> FONT;
            case "background" -> BACKGROUND;
            case "text-decoration" -> TEXT_DECORATION;
            case "outline" -> OUTLINE;
            default -> null;
        };
    }

    /**
     * Reads a complete value.
     *
     * @return NULL if it's wrong. The declaration doesn't count then.
     */
    @Nullable
    static StyleChange parse(@NotNull String name, @NotNull TokenReader tokens) {
        List<StyleProperty> properties = getProperties(name);
        if ((properties == null) || tokens.isFinished()) return null;
        tokens.restart();
        StyleChange initial = null;
        StyleChange keyword = null;
        for (StyleProperty property : properties) {
            StyleChange change = property.parseKeyword(tokens);
            if (change != null) keyword = change.then(keyword);
            initial = ((StyleChange) property::setInitial).then(initial);
        }
        if (keyword != null) return keyword;
        StyleChange change = switch (name) {
            case "font" -> parseFont(tokens);
            case "background" -> parseBackground(tokens);
            default -> parseInAnyOrder(properties, tokens);
        };
        return ((change != null) && tokens.isFinished()) ? initial.then(change) : null;
    }

    /**
     * Every property can appear once, in any order, and none has to.
     */
    @Nullable
    private static StyleChange parseInAnyOrder(@NotNull List<StyleProperty> properties, @NotNull TokenReader tokens) {
        StyleChange result = null;
        int found = 0;
        while (!tokens.isFinished()) {
            StyleChange change = null;
            for (int i = 0; (change == null) && (i < properties.size()); i++) {
                if ((found & (1 << i)) != 0) continue;
                change = properties.get(i).parsePart(tokens);
                if (change != null) found |= 1 << i;
            }
            if (change == null) return null;
            result = change.then(result);
        }
        return result;
    }

    @Nullable
    private static StyleChange parseFont(@NotNull TokenReader tokens) {
        StyleChange result = null;
        while (true) {
            tokens.skipSpaces();
            if (tokens.peek().is(Type.WORD) && IGNORED_FONT_WORDS.contains(tokens.peek().text().toLowerCase(Locale.ROOT))) {
                tokens.next();
                continue;
            }
            StyleChange change = StyleProperty.FONT_STYLE.parsePart(tokens);
            if (change == null) change = StyleProperty.FONT_WEIGHT.parsePart(tokens);
            if (change == null) break;
            result = change.then(result);
        }
        StyleChange size = StyleProperty.FONT_SIZE.parsePart(tokens);
        if (size == null) return null;
        tokens.skipSpaces();
        StyleChange lineHeight = null;
        if (tokens.peek().isDelimiter('/')) {
            tokens.next();
            lineHeight = StyleProperty.LINE_HEIGHT.parsePart(tokens);
            if (lineHeight == null) return null;
        }
        StyleChange family = StyleProperty.FONT_FAMILY.parsePart(tokens);
        return (family == null) ? null : size.then(lineHeight).then(family).then(result);
    }

    /**
     * Only the color and the image count, but all other parts have to be valid. If there are several images above each other, it's the first one.
     */
    @Nullable
    private static StyleChange parseBackground(@NotNull TokenReader tokens) {
        CssColor color = null;
        StyleChange image = null;
        while (!tokens.isFinished()) {
            // Only the last layer can have a color
            if ((color != null) && tokens.peek().is(Type.COMMA)) return null;
            CssColor nextColor = (color == null) ? ColorParser.parse(tokens) : null;
            if (nextColor != null) {
                color = nextColor;
                continue;
            }
            StyleChange nextImage = StyleProperty.BACKGROUND_IMAGE.parsePart(tokens);
            if (nextImage != null) {
                if (image == null) image = nextImage;
                continue;
            }
            CssToken token = tokens.nextAfterSpaces();
            boolean word = token.is(Type.WORD) && IGNORED_BACKGROUND_WORDS.contains(token.text().toLowerCase(Locale.ROOT));
            boolean length = token.is(Type.NUMBER) || token.is(Type.PERCENTAGE) || token.is(Type.DIMENSION);
            if (!word && !length && !token.is(Type.COMMA) && !token.isDelimiter('/')) return null;
        }
        CssColor result = (color != null) ? color : CssColor.TRANSPARENT;
        return ((StyleChange) (style, context) -> style.backgroundColor = result).then(image);
    }

}
