package de.keksuccino.persephone.media.subtitle.vtt.css;

import de.keksuccino.persephone.media.subtitle.vtt.css.CssToken.Type;
import de.keksuccino.persephone.media.subtitle.vtt.file.CueNode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Reads what stands in the brackets of {@code ::cue(...)}: selectors for the tags in the text of a cue (Selectors Level 4, with the special rules of section 8.2.1 of the WebVTT specification).<br><br>
 *
 * The methods return NULL if a selector is invalid. The complete rule doesn't count then, also if its other selectors are fine.
 */
final class SelectorParser {

    /** Pseudo-classes that are valid, but never match anything in a cue. */
    private static final Set<String> NEVER_MATCHING = Set.of("active", "any-link", "autofill", "blank", "checked", "current", "default", "defined", "disabled", "enabled", "focus", "focus-visible", "focus-within", "fullscreen", "hover", "in-range", "indeterminate", "invalid", "link", "optional", "out-of-range", "placeholder-shown", "playing", "paused", "read-write", "required", "scope", "target", "user-invalid", "user-valid", "valid", "visited");
    /** How deep selectors can be inside of each other, like {@code :not(:is(b))}. */
    private static final int MAX_DEPTH = 8;
    /** How many parts with relations between them a selector can have, like {@code b > i}. Checking one of them calls the check for the next one, and that must not go too deep. */
    private static final int MAX_PARTS = 100;

    private int depth;
    private boolean usesTime;

    /**
     * If any of the selectors depends on the time, so other elements can match while the cue is visible.
     */
    boolean usesTime() {
        return this.usesTime;
    }

    /**
     * Reads a list with commas. It matches if any of its selectors does.
     */
    @Nullable
    NodeMatcher parseList(@NotNull TokenReader tokens) {
        if (this.depth == MAX_DEPTH) return null;
        this.depth++;
        List<NodeMatcher> matchers = new ArrayList<>(1);
        while (true) {
            NodeMatcher matcher = this.parseComplex(tokens.readUntil(Type.COMMA));
            if (matcher == null) return null;
            matchers.add(matcher);
            if (tokens.isAtEnd()) break;
            tokens.next();
        }
        this.depth--;
        return NodeMatcher.anyOf(matchers);
    }

    /**
     * Reads one selector, which can have several parts with a relation between them, like {@code b > i}.
     */
    @Nullable
    private NodeMatcher parseComplex(@NotNull TokenReader tokens) {
        tokens.skipSpaces();
        NodeMatcher result = this.parseCompound(tokens);
        for (int parts = 1; (result != null) && (parts <= MAX_PARTS); parts++) {
            boolean space = tokens.peek().is(Type.SPACE);
            tokens.skipSpaces();
            if (tokens.isAtEnd()) return result;
            char relation = ' ';
            CssToken token = tokens.peek();
            if (token.isDelimiter('>') || token.isDelimiter('+') || token.isDelimiter('~')) {
                relation = token.text().charAt(0);
                tokens.next();
                tokens.skipSpaces();
            } else if (!space) {
                return null;
            }
            NodeMatcher next = this.parseCompound(tokens);
            if (next == null) return null;
            result = NodeMatcher.allOf(List.of(next, relate(result, relation)));
        }
        return null;
    }

    /**
     * Makes a selector that matches if another node with a certain relation to the node matches.
     */
    @NotNull
    private static NodeMatcher relate(@NotNull NodeMatcher other, char relation) {
        return switch (relation) {
            case '>' -> (node, context) -> (node.getParent() != null) && other.matches(node.getParent(), context);
            case '+' -> (node, context) -> {
                CueNode previous = findSibling(node, -1, null);
                return (previous != null) && other.matches(previous, context);
            };
            case '~' -> (node, context) -> {
                for (CueNode previous = findSibling(node, -1, null); (previous != null) && context.countStep(); previous = findSibling(previous, -1, null)) {
                    if (other.matches(previous, context)) return true;
                }
                return false;
            };
            default -> (node, context) -> {
                for (CueNode parent = node.getParent(); (parent != null) && context.countStep(); parent = parent.getParent()) {
                    if (other.matches(parent, context)) return true;
                }
                return false;
            };
        };
    }

    /**
     * Finds the next element with the same parent. Text doesn't count.
     *
     * @param step 1 for the ones behind the node, -1 for the ones in front of it.
     * @param type NULL for any type.
     */
    @Nullable
    private static CueNode findSibling(@NotNull CueNode node, int step, @Nullable CueNode.Type type) {
        if (node.getParent() == null) return null;
        List<CueNode> siblings = node.getParent().getChildren();
        for (int i = node.getPosition() + step; (i >= 0) && (i < siblings.size()); i += step) {
            CueNode sibling = siblings.get(i);
            if (sibling.isElement() && ((type == null) || (sibling.getType() == type))) return sibling;
        }
        return null;
    }

    /**
     * Reads the conditions for a single node that directly follow each other, like {@code b.loud:past}.
     */
    @Nullable
    NodeMatcher parseCompound(@NotNull TokenReader tokens) {
        List<NodeMatcher> conditions = new ArrayList<>(2);
        NodeMatcher tag = this.parseTag(tokens);
        if (tag != null) conditions.add(tag);
        while (true) {
            CssToken token = tokens.peek();
            NodeMatcher condition;
            if (token.is(Type.HASH)) {
                condition = token.flag() ? matchId(token.text()) : null;
                tokens.next();
            } else if (token.isDelimiter('.')) {
                tokens.next();
                String name = tokens.peek().text();
                condition = tokens.next().is(Type.WORD) ? ((node, context) -> node.getClasses().contains(name)) : null;
            } else if (token.is(Type.OPEN_SQUARE)) {
                condition = parseAttribute(tokens.readBlock(tokens.next()));
            } else if (token.is(Type.COLON)) {
                tokens.next();
                condition = this.parsePseudoClass(tokens);
            } else {
                return conditions.isEmpty() ? null : NodeMatcher.allOf(conditions);
            }
            if (condition == null) return null;
            conditions.add(condition);
        }
    }

    /**
     * Only the whole cue can have an ID.
     */
    @NotNull
    private static NodeMatcher matchId(@NotNull String id) {
        return (node, context) -> (node.getType() == CueNode.Type.ROOT) && context.cueId().equals(id);
    }

    /**
     * Reads the name of a tag or a star, maybe with an empty namespace in front of it.
     *
     * @return NULL if there is none. Then nothing got read.
     */
    @Nullable
    private NodeMatcher parseTag(@NotNull TokenReader tokens) {
        int start = tokens.getPosition();
        if (tokens.peek().isDelimiter('*')) tokens.next();
        if (tokens.peek().isDelimiter('|')) {
            tokens.next();
        } else {
            tokens.setPosition(start);
        }
        CssToken token = tokens.next();
        if (token.isDelimiter('*')) return NodeMatcher.ALL;
        if (!token.is(Type.WORD)) {
            tokens.setPosition(start);
            return null;
        }
        String name = token.text().toLowerCase(Locale.ROOT);
        return (node, context) -> name.equals(node.getType().getTag());
    }

    /**
     * Reads a condition like {@code [voice="Kathryn"]}. There are two attributes: the name of a voice, and the language of a tag for languages or of the whole cue.
     */
    @Nullable
    private static NodeMatcher parseAttribute(@NotNull TokenReader tokens) {
        CssToken name = tokens.nextAfterSpaces();
        if (!name.is(Type.WORD)) return null;
        String attribute = name.text().toLowerCase(Locale.ROOT);
        if (tokens.isFinished()) return (node, context) -> getAttribute(node, attribute) != null;
        char operator = tokens.next().text().charAt(0);
        if ((operator != '=') && (("~|^$*".indexOf(operator) < 0) || !tokens.next().isDelimiter('='))) return null;
        CssToken value = tokens.nextAfterSpaces();
        if (!value.is(Type.WORD) && !value.is(Type.STRING)) return null;
        CssToken option = tokens.nextAfterSpaces();
        boolean ignoresCase = option.isWord("i");
        if ((!option.is(Type.END) && !ignoresCase && !option.isWord("s")) || !tokens.isFinished()) return null;
        String expected = ignoresCase ? value.text().toLowerCase(Locale.ROOT) : value.text();
        return (node, context) -> {
            String actual = getAttribute(node, attribute);
            return (actual != null) && isEqual(ignoresCase ? actual.toLowerCase(Locale.ROOT) : actual, expected, operator);
        };
    }

    @Nullable
    private static String getAttribute(@NotNull CueNode node, @NotNull String name) {
        CueNode.Type type = node.getType();
        if (name.equals("voice")) return (type == CueNode.Type.VOICE) ? node.getValue() : null;
        if (!name.equals("lang")) return null;
        return ((type == CueNode.Type.LANGUAGE) || ((type == CueNode.Type.ROOT) && !node.getLanguage().isEmpty())) ? node.getLanguage() : null;
    }

    private static boolean isEqual(@NotNull String actual, @NotNull String expected, char operator) {
        return switch (operator) {
            case '=' -> actual.equals(expected);
            case '|' -> actual.equals(expected) || actual.startsWith(expected + "-");
            case '~' -> !expected.isEmpty() && (expected.indexOf(' ') < 0) && (" " + actual + " ").contains(" " + expected + " ");
            case '^' -> !expected.isEmpty() && actual.startsWith(expected);
            case '$' -> !expected.isEmpty() && actual.endsWith(expected);
            default -> !expected.isEmpty() && actual.contains(expected);
        };
    }

    /**
     * Reads what stands behind a colon. A second colon would be a pseudo-element, which can't be in a cue.
     */
    @Nullable
    private NodeMatcher parsePseudoClass(@NotNull TokenReader tokens) {
        CssToken token = tokens.next();
        String name = token.text().toLowerCase(Locale.ROOT);
        if (token.is(Type.FUNCTION)) return this.parsePseudoFunction(name, tokens.readBlock(token));
        if (!token.is(Type.WORD)) return null;
        return switch (name) {
            case "root" -> (node, context) -> node.getType() == CueNode.Type.ROOT;
            case "past" -> {
                this.usesTime = true;
                yield (node, context) -> node.isPast(context.time());
            }
            case "future" -> {
                this.usesTime = true;
                yield (node, context) -> node.isFuture(context.time());
            }
            case "empty" -> (node, context) -> node.getChildren().isEmpty();
            case "first-child" -> (node, context) -> findSibling(node, -1, null) == null;
            case "last-child" -> (node, context) -> findSibling(node, 1, null) == null;
            case "only-child" -> (node, context) -> (findSibling(node, -1, null) == null) && (findSibling(node, 1, null) == null);
            case "first-of-type" -> (node, context) -> findSibling(node, -1, node.getType()) == null;
            case "last-of-type" -> (node, context) -> findSibling(node, 1, node.getType()) == null;
            case "only-of-type" -> (node, context) -> (findSibling(node, -1, node.getType()) == null) && (findSibling(node, 1, node.getType()) == null);
            default -> NEVER_MATCHING.contains(name) ? NodeMatcher.NONE : null;
        };
    }

    @Nullable
    private NodeMatcher parsePseudoFunction(@NotNull String name, @NotNull TokenReader tokens) {
        return switch (name) {
            case "is", "where" -> this.parseList(tokens);
            case "not" -> {
                NodeMatcher matcher = this.parseList(tokens);
                yield (matcher == null) ? null : ((node, context) -> !matcher.matches(node, context));
            }
            case "lang" -> parseLanguages(tokens);
            case "nth-child" -> parsePosition(tokens, -1, false);
            case "nth-last-child" -> parsePosition(tokens, 1, false);
            case "nth-of-type" -> parsePosition(tokens, -1, true);
            case "nth-last-of-type" -> parsePosition(tokens, 1, true);
            default -> null;
        };
    }

    /**
     * Reads a list of language ranges like {@code en, "*-CH"}.
     */
    @Nullable
    private static NodeMatcher parseLanguages(@NotNull TokenReader tokens) {
        List<String> ranges = new ArrayList<>(1);
        while (true) {
            CssToken token = tokens.nextAfterSpaces();
            if (!token.is(Type.WORD) && !token.is(Type.STRING)) return null;
            ranges.add(token.text().toLowerCase(Locale.ROOT));
            CssToken separator = tokens.nextAfterSpaces();
            if (separator.is(Type.END)) break;
            if (!separator.is(Type.COMMA)) return null;
        }
        return (node, context) -> {
            for (String range : ranges) {
                if (isInRange(node.getLanguage().toLowerCase(Locale.ROOT), range)) return true;
            }
            return false;
        };
    }

    /**
     * Compares a language tag with a range (RFC 4647, section 3.3.2): {@code en} contains {@code en-GB}, and other parts can be between the ones that the range has. Both are in lower case.
     */
    static boolean isInRange(@NotNull String language, @NotNull String range) {
        if (range.isEmpty() || language.isEmpty()) return range.isEmpty() && language.isEmpty();
        String[] parts = language.split("-", -1);
        String[] wanted = range.split("-", -1);
        if (!wanted[0].equals("*") && !wanted[0].equals(parts[0])) return false;
        int part = 1;
        for (int i = 1; i < wanted.length; i++) {
            if (wanted[i].equals("*")) continue;
            while ((part < parts.length) && !parts[part].equals(wanted[i])) {
                // A single letter starts an extension, which is something else
                if (parts[part].length() == 1) return false;
                part++;
            }
            if (part == parts.length) return false;
            part++;
        }
        return true;
    }

    /**
     * Reads the position of a node among its siblings, like {@code 3}, {@code odd} or {@code 2n+1}.
     *
     * @param step In which direction the siblings get counted that are closer to the first one.
     */
    @Nullable
    private static NodeMatcher parsePosition(@NotNull TokenReader tokens, int step, boolean sameType) {
        StringBuilder text = new StringBuilder();
        while (!tokens.isFinished()) {
            CssToken token = tokens.next();
            switch (token.type()) {
                case NUMBER -> text.append((token.number() >= 0.0) ? "+" : "").append(token.flag() ? String.valueOf((long) token.number()) : "?");
                case DIMENSION -> text.append(token.flag() ? String.valueOf((long) token.number()) : "?").append(token.text());
                case WORD, DELIMITER -> text.append(token.text());
                default -> {
                    return null;
                }
            }
        }
        int[] formula = parseFormula(text.toString().toLowerCase(Locale.ROOT));
        if (formula == null) return null;
        int factor = formula[0];
        int offset = formula[1];
        return (node, context) -> {
            int position = 1;
            for (CueNode sibling = findSibling(node, step, sameType ? node.getType() : null); (sibling != null) && context.countStep(); sibling = findSibling(sibling, step, sameType ? node.getType() : null)) position++;
            int difference = position - offset;
            return (factor == 0) ? (difference == 0) : (((difference % factor) == 0) && ((difference / factor) >= 0));
        };
    }

    /**
     * @param text Without spaces.
     * @return The numbers A and B of {@code An+B}. NULL if it's something else.
     */
    static int @Nullable [] parseFormula(@NotNull String text) {
        if (text.equals("odd")) return new int[] {2, 1};
        if (text.equals("even")) return new int[] {2, 0};
        int letter = text.indexOf('n');
        String factor = (letter < 0) ? "0" : text.substring(0, letter);
        String offset = (letter < 0) ? text : text.substring(letter + 1);
        if (factor.isEmpty() || factor.equals("+") || factor.equals("-")) factor += "1";
        // The sign can be a token of its own, with another one in the number behind it
        offset = offset.replace("++", "+").replace("-+", "-");
        if (offset.isEmpty()) offset = "0";
        if (!factor.matches("[+-]?[0-9]{1,8}") || !offset.matches("[+-]?[0-9]{1,8}")) return null;
        return new int[] {Integer.parseInt(factor), Integer.parseInt(offset)};
    }

}
