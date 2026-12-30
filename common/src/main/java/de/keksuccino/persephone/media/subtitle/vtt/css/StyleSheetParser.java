package de.keksuccino.persephone.media.subtitle.vtt.css;

import de.keksuccino.persephone.media.subtitle.vtt.css.CssToken.Type;
import de.keksuccino.persephone.media.subtitle.vtt.css.StyleRule.Declaration;
import de.keksuccino.persephone.media.subtitle.vtt.css.StyleRule.Target;
import de.keksuccino.persephone.media.subtitle.vtt.file.CueNode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Reads the content of a style block (CSS Syntax Module Level 3, section 5). Everything that is wrong or unknown gets skipped like in a browser: a declaration up to its semicolon, and a rule up to its closing bracket.
 */
final class StyleSheetParser {

    /** Style sheets for subtitles have less than a hundred. */
    private static final int MAX_RULES = 10_000;
    /** How deep rules can be in {@code @media} and the like. */
    private static final int MAX_DEPTH = 16;

    private final List<StyleRule> rules;

    /**
     * @param rules Gets all rules in their order.
     */
    StyleSheetParser(@NotNull List<StyleRule> rules) {
        this.rules = rules;
    }

    void parse(@NotNull String styleSheet) {
        this.parseRules(new TokenReader(CssTokenizer.split(styleSheet)), 0);
    }

    private void parseRules(@NotNull TokenReader tokens, int depth) {
        while (!tokens.isFinished() && (this.rules.size() < MAX_RULES)) {
            if (tokens.peek().is(Type.AT_RULE)) {
                this.parseAtRule(tokens, depth);
                continue;
            }
            TokenReader selectors = tokens.readUntil(Type.OPEN_CURLY);
            CssToken bracket = tokens.next();
            // Without a block, it's the end of the style sheet
            if (!bracket.is(Type.OPEN_CURLY)) return;
            TokenReader block = tokens.readBlock(bracket);
            List<Target> targets = parseSelectors(selectors);
            if (targets == null) continue;
            List<Declaration> declarations = parseDeclarations(block);
            if (!declarations.isEmpty()) this.rules.add(new StyleRule(targets, declarations));
        }
    }

    /**
     * Rules that only count under a condition are the only ones that can matter for cues. The condition itself is about the window of a browser, which doesn't exist here, so only the simple cases count.
     */
    private void parseAtRule(@NotNull TokenReader tokens, int depth) {
        String name = tokens.next().text().toLowerCase(Locale.ROOT);
        int start = tokens.getPosition();
        while (!tokens.isAtEnd() && !tokens.peek().is(Type.SEMICOLON) && !tokens.peek().is(Type.OPEN_CURLY)) {
            CssToken token = tokens.next();
            if (token.opensBlock()) tokens.readBlock(token);
        }
        TokenReader condition = tokens.since(start);
        CssToken token = tokens.next();
        if (!token.is(Type.OPEN_CURLY)) return;
        TokenReader block = tokens.readBlock(token);
        if (depth == MAX_DEPTH) return;
        boolean counts = switch (name) {
            case "layer" -> true;
            case "supports" -> !condition.nextAfterSpaces().isWord("not");
            case "media" -> isScreen(condition);
            default -> false;
        };
        if (counts) this.parseRules(block, depth + 1);
    }

    /**
     * If a media query is only about the type of the device, and a screen fits.
     */
    private static boolean isScreen(@NotNull TokenReader query) {
        boolean first = true;
        while (!query.isFinished()) {
            CssToken token = query.next();
            if (token.isWord("screen") || token.isWord("all")) {
                CssToken next = query.nextAfterSpaces();
                if (next.is(Type.END) || next.is(Type.COMMA)) return true;
            }
            first = false;
            query.readUntil(Type.COMMA);
            query.next();
        }
        // An empty one is always true
        return first;
    }

    /**
     * @return NULL if any of them is invalid.
     */
    @Nullable
    private static List<Target> parseSelectors(@NotNull TokenReader tokens) {
        List<Target> targets = new ArrayList<>(1);
        while (true) {
            Target target = parseSelector(tokens.readUntil(Type.COMMA));
            if (target == null) return null;
            targets.add(target);
            if (tokens.isAtEnd()) return targets;
            tokens.next();
        }
    }

    /**
     * Reads a selector like {@code ::cue}, {@code ::cue(b)} or {@code ::cue-region(#top)}. In front of the colons, there can be a selector for the video element, but the specification doesn't let it match anything, apart from a star.
     */
    @Nullable
    private static Target parseSelector(@NotNull TokenReader tokens) {
        tokens.skipSpaces();
        boolean matchesVideo = true;
        if (!isPseudoElement(tokens)) {
            matchesVideo = tokens.peek().isDelimiter('*');
            int start = tokens.getPosition();
            while (!tokens.isAtEnd() && !isPseudoElement(tokens)) {
                CssToken token = tokens.next();
                if (token.opensBlock()) tokens.readBlock(token);
            }
            TokenReader video = tokens.since(start);
            if (new SelectorParser().parseList(video) == null) return null;
            video.restart();
            video.next();
            matchesVideo &= video.isAtEnd();
        }
        if (tokens.isAtEnd()) return new Target(false, NodeMatcher.NONE, null, false);
        tokens.next();
        tokens.next();
        CssToken token = tokens.next();
        String name = token.text().toLowerCase(Locale.ROOT);
        TokenReader arguments = token.is(Type.FUNCTION) ? tokens.readBlock(token) : null;
        if (((arguments == null) && !token.is(Type.WORD)) || !tokens.isFinished()) return null;
        Target target = switch (name) {
            case "cue" -> parseCueSelector(arguments);
            case "cue-region" -> parseRegionSelector(arguments);
            // Rules for other parts of a page don't matter, but they make a list of selectors invalid if nobody knows them
            default -> (name.equals("before") || name.equals("after") || name.equals("backdrop")) ? new Target(false, NodeMatcher.NONE, null, false) : null;
        };
        return ((target == null) || matchesVideo) ? target : new Target(false, NodeMatcher.NONE, null, false);
    }

    private static boolean isPseudoElement(@NotNull TokenReader tokens) {
        int start = tokens.getPosition();
        boolean result = tokens.next().is(Type.COLON) && tokens.next().is(Type.COLON);
        tokens.setPosition(start);
        return result;
    }

    /**
     * @param arguments NULL if there are no brackets. Then it's the whole cue.
     */
    @Nullable
    private static Target parseCueSelector(@Nullable TokenReader arguments) {
        if (arguments == null) return new Target(false, (node, context) -> node.getType() == CueNode.Type.ROOT, null, false);
        SelectorParser parser = new SelectorParser();
        NodeMatcher matcher = parser.parseList(arguments);
        return (matcher == null) ? null : new Target(false, matcher, null, parser.usesTime());
    }

    /**
     * Only an ID can select regions.
     */
    @Nullable
    private static Target parseRegionSelector(@Nullable TokenReader arguments) {
        if (arguments == null) return new Target(true, NodeMatcher.NONE, null, false);
        CssToken token = arguments.nextAfterSpaces();
        if (token.is(Type.HASH) && token.flag() && arguments.isFinished()) return new Target(true, NodeMatcher.NONE, token.text(), false);
        arguments.restart();
        return (new SelectorParser().parseList(arguments) == null) ? null : new Target(false, NodeMatcher.NONE, null, false);
    }

    @NotNull
    private static List<Declaration> parseDeclarations(@NotNull TokenReader block) {
        List<Declaration> declarations = new ArrayList<>();
        while (!block.isFinished()) {
            Declaration declaration = parseDeclaration(block.readUntil(Type.SEMICOLON));
            if (declaration != null) declarations.add(declaration);
            block.next();
        }
        return declarations;
    }

    /**
     * @return NULL if it's invalid, or if it's about something that cues don't have.
     */
    @Nullable
    private static Declaration parseDeclaration(@NotNull TokenReader tokens) {
        CssToken token = tokens.nextAfterSpaces();
        if (!token.is(Type.WORD) || !tokens.nextAfterSpaces().is(Type.COLON)) return null;
        String name = token.text().toLowerCase(Locale.ROOT);
        int start = tokens.getPosition();
        int end = start;
        boolean important = false;
        while (!tokens.isAtEnd()) {
            CssToken next = tokens.next();
            if (next.opensBlock()) tokens.readBlock(next);
            if (next.isDelimiter('!')) {
                // Nothing else can be behind it
                important = tokens.nextAfterSpaces().isWord("important") && tokens.isFinished();
                if (!important) return null;
                break;
            }
            end = tokens.getPosition();
        }
        tokens.setPosition(end);
        TokenReader value = tokens.since(start);
        StyleProperty property = StyleProperty.find(name);
        StyleChange change = (property != null) ? property.parse(value) : ShorthandParser.parse(name, value);
        if (change == null) return null;
        List<StyleProperty> properties = (property != null) ? List.of(property) : ShorthandParser.getProperties(name);
        return new Declaration(change, properties.contains(StyleProperty.FONT_SIZE), properties.stream().anyMatch(part -> part.affectsLayout), important);
    }

}
