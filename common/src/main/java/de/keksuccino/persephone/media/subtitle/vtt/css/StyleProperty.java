package de.keksuccino.persephone.media.subtitle.vtt.css;

import de.keksuccino.persephone.media.subtitle.vtt.css.CssToken.Type;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * The properties that a style sheet can set for cues (section 8.2.1 of the WebVTT specification). {@link ShorthandParser} knows the names that stand for several of them.
 */
enum StyleProperty {

    COLOR("color", true, false, PropertyValues::parseColor, (from, to) -> to.color = from.color),
    VISIBILITY("visibility", true, false, PropertyValues::parseVisibility, (from, to) -> to.visible = from.visible),
    FONT_FAMILY("font-family", true, true, PropertyValues::parseFontFamily, (from, to) -> to.fontFamilies = from.fontFamilies),
    FONT_SIZE("font-size", true, true, PropertyValues::parseFontSize, (from, to) -> to.fontSize = from.fontSize),
    FONT_WEIGHT("font-weight", true, true, PropertyValues::parseFontWeight, (from, to) -> to.fontWeight = from.fontWeight),
    FONT_STYLE("font-style", true, true, PropertyValues::parseFontStyle, (from, to) -> to.italic = from.italic),
    LINE_HEIGHT("line-height", true, true, PropertyValues::parseLineHeight, (from, to) -> {
        to.lineHeight = from.lineHeight;
        to.lineHeightIsFactor = from.lineHeightIsFactor;
    }),
    WHITE_SPACE("white-space", true, true, PropertyValues::parseWhiteSpace, (from, to) -> to.whiteSpace = from.whiteSpace),
    TEXT_SHADOW("text-shadow", true, false, PropertyValues::parseTextShadow, (from, to) -> to.shadows = from.shadows),
    RUBY_POSITION("ruby-position", true, true, PropertyValues::parseRubyPosition, (from, to) -> to.rubyOver = from.rubyOver),
    TEXT_COMBINE_UPRIGHT("text-combine-upright", true, true, PropertyValues::parseTextCombineUpright, (from, to) -> to.combinesUpright = from.combinesUpright),
    OPACITY("opacity", false, false, PropertyValues::parseOpacity, (from, to) -> to.opacity = from.opacity),
    BACKGROUND_COLOR("background-color", false, false, tokens -> PropertyValues.parseColor(tokens, (style, color) -> style.backgroundColor = color), (from, to) -> to.backgroundColor = from.backgroundColor),
    BACKGROUND_IMAGE("background-image", false, false, GradientParser::parse, (from, to) -> to.backgroundGradient = from.backgroundGradient),
    TEXT_DECORATION_LINE("text-decoration-line", false, false, PropertyValues::parseDecorationLine, (from, to) -> to.decorationLines = from.decorationLines),
    TEXT_DECORATION_STYLE("text-decoration-style", false, false, PropertyValues::parseDecorationStyle, (from, to) -> to.decorationStyle = from.decorationStyle),
    TEXT_DECORATION_COLOR("text-decoration-color", false, false, tokens -> PropertyValues.parseColor(tokens, (style, color) -> style.decorationColor = color), (from, to) -> to.decorationColor = from.decorationColor),
    TEXT_DECORATION_THICKNESS("text-decoration-thickness", false, false, PropertyValues::parseDecorationThickness, (from, to) -> to.decorationThickness = from.decorationThickness),
    OUTLINE_COLOR("outline-color", false, false, PropertyValues::parseOutlineColor, (from, to) -> to.outlineColor = from.outlineColor),
    OUTLINE_STYLE("outline-style", false, false, PropertyValues::parseOutlineStyle, (from, to) -> to.outlineStyle = from.outlineStyle),
    OUTLINE_WIDTH("outline-width", false, false, PropertyValues::parseOutlineWidth, (from, to) -> to.outlineWidth = from.outlineWidth),
    OUTLINE_OFFSET("outline-offset", false, false, PropertyValues::parseOutlineOffset, (from, to) -> to.outlineOffset = from.outlineOffset);

    private static final Map<String, StyleProperty> BY_NAME = new HashMap<>();

    static {
        for (StyleProperty property : values()) BY_NAME.put(property.name, property);
    }

    private final String name;
    private final boolean inherited;
    /** If it can move something, so the cue needs a new layout. Selectors that depend on the time can't set these. */
    final boolean affectsLayout;
    private final Function<TokenReader, StyleChange> parser;
    private final BiConsumer<CueStyle, CueStyle> copier;

    /**
     * @param parser Gives NULL for a wrong value. It doesn't have to read everything, what is left makes the value wrong too.
     * @param copier Copies the property from the first style to the second one.
     */
    StyleProperty(@NotNull String name, boolean inherited, boolean affectsLayout, @NotNull Function<TokenReader, StyleChange> parser, @NotNull BiConsumer<CueStyle, CueStyle> copier) {
        this.name = name;
        this.inherited = inherited;
        this.affectsLayout = affectsLayout;
        this.parser = parser;
        this.copier = copier;
    }

    /**
     * @param name In lower case.
     * @return NULL if cues can't have a property with this name.
     */
    @Nullable
    static StyleProperty find(@NotNull String name) {
        return BY_NAME.get(name);
    }

    /**
     * Reads a complete value.
     *
     * @return NULL if it's wrong. The declaration doesn't count then.
     */
    @Nullable
    StyleChange parse(@NotNull TokenReader tokens) {
        StyleChange change = this.parseKeyword(tokens);
        if (change != null) return change;
        change = this.parser.apply(tokens);
        return ((change != null) && tokens.isFinished()) ? change : null;
    }

    /**
     * Reads the start of a value that contains several properties. Doesn't move the reader if it's something else.
     */
    @Nullable
    StyleChange parsePart(@NotNull TokenReader tokens) {
        tokens.skipSpaces();
        int start = tokens.getPosition();
        StyleChange change = this.parser.apply(tokens);
        if (change == null) tokens.setPosition(start);
        return change;
    }

    /**
     * Reads the words that all properties know.
     *
     * @return NULL if it's something else.
     */
    @Nullable
    StyleChange parseKeyword(@NotNull TokenReader tokens) {
        CssToken token = tokens.nextAfterSpaces();
        boolean single = token.is(Type.WORD) && tokens.isFinished();
        tokens.restart();
        if (!single) return null;
        return switch (token.text().toLowerCase(Locale.ROOT)) {
            case "inherit" -> (style, context) -> this.copier.accept(context.parent(), style);
            case "unset" -> this.inherited ? ((style, context) -> this.copier.accept(context.parent(), style)) : this::setInitial;
            case "initial" -> this::setInitial;
            case "revert", "revert-layer" -> (style, context) -> this.copier.accept(context.original(), style);
            default -> null;
        };
    }

    /**
     * Sets what the property has in a web page without any style sheets.
     */
    void setInitial(@NotNull CueStyle style, @NotNull StyleChange.Context context) {
        CueStyle initial = new CueStyle();
        initial.reset();
        initial.color = 0xFF000000;
        initial.visible = true;
        initial.fontFamilies = List.of(PropertyValues.DEFAULT_FAMILY);
        initial.fontSize = CssLength.MEDIUM_FONT_SIZE * context.viewport().getPixelScale();
        initial.fontWeight = 400;
        initial.lineHeight = Double.NaN;
        initial.whiteSpace = WhiteSpace.NORMAL;
        initial.shadows = List.of();
        initial.rubyOver = true;
        this.copier.accept(initial, style);
    }

}
