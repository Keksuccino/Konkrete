package de.keksuccino.persephone.rendering.glsl;

import de.keksuccino.persephone.rendering.glsl.GlslLexer.Range;
import de.keksuccino.persephone.rendering.glsl.GlslLexer.Token;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * All {@code #} lines of a shader, to find out if its macros have to get resolved before it can get translated.
 *
 * <p>The translation needs to know all uniforms and if the shader has a {@code main} and a {@code mainImage}. If one of them comes out of a macro or only exists under a condition, only a real
 * preprocessor can tell. All other shaders must not get preprocessed, because the preprocessor doesn't know which extensions the GPU supports. It would pick the wrong branch of conditions about
 * them, while the compiler, which gets the code later, picks the right one. So this only looks at the structure of the code and never evaluates a condition.</p>
 */
final class GlslDirectives {

    private static final Set<String> UNIFORM = Set.of("uniform");
    private static final Set<String> VOID = Set.of("void");

    private final String code;
    private final List<Token> tokens;
    private final List<Directive> directives;

    private GlslDirectives(@NotNull String code, @NotNull List<Directive> directives) {
        this.code = code;
        this.tokens = GlslLexer.tokenize(code);
        this.directives = directives;
    }

    static boolean needPreprocessing(@NotNull String code, @NotNull GlslMode mode) {
        List<Directive> directives = findDirectives(code);
        return !directives.isEmpty() && (hasBrokenConditions(directives) || new GlslDirectives(code, directives).affectUniformsOrEntryPoints(mode));
    }

    private boolean affectUniformsOrEntryPoints(@NotNull GlslMode mode) {
        Map<String, List<Macro>> macros = this.findMacros();
        for (Range uniform : this.findUniforms()) {
            if ((this.getConditionDepth(uniform.start()) > 0) || this.containsMacro(uniform, macros.keySet())) return true;
        }
        Set<String> uniformMacros = findMacrosFor(macros, UNIFORM);
        if (this.isAnyMacroUsed(uniformMacros)) return true;

        Set<String> entryPoints = mode.allowsShadertoy() ? Set.of("main", "mainImage") : Set.of("main");
        Set<String> entryPointMacros = findEntryPointMacros(macros, entryPoints);
        if (this.isAnyMacroUsed(entryPointMacros)) return true;

        Set<String> voidMacros = findMacrosFor(macros, VOID);
        for (int i = 0; i < this.tokens.size(); i++) {
            if (this.isInDirective(this.tokens.get(i).start())) continue;
            if (this.isMacroCallWithDeclaration(i, macros.keySet(), entryPoints, uniformMacros, entryPointMacros, voidMacros)) return true;
            if (this.isIndirectEntryPoint(i, macros.keySet(), entryPoints, entryPointMacros, voidMacros)) return true;
        }
        return false;
    }

    /**
     * Something like {@code DECLARE(uniform float, speed)} or {@code DEFINE(void, main)}.
     */
    private boolean isMacroCallWithDeclaration(int index, @NotNull Set<String> macros, @NotNull Set<String> entryPoints, @NotNull Set<String> uniformMacros, @NotNull Set<String> entryPointMacros, @NotNull Set<String> voidMacros) {
        if (((index + 1) >= this.tokens.size()) || !macros.contains(this.tokens.get(index).text()) || !this.tokens.get(index + 1).is("(")) return false;
        int end = GlslLexer.findClosing(this.tokens, index + 1, "(", ")");
        if (end < 0) return false;
        if (this.containsAny(index + 2, end, UNIFORM, uniformMacros)) return true;
        return this.containsAny(index + 2, end, entryPoints, entryPointMacros) && this.containsAny(index + 2, end, VOID, voidMacros);
    }

    /**
     * A {@code void main(} where one of the words comes from a macro, or that is inside a condition.
     */
    private boolean isIndirectEntryPoint(int index, @NotNull Set<String> macros, @NotNull Set<String> entryPoints, @NotNull Set<String> entryPointMacros, @NotNull Set<String> voidMacros) {
        if ((index + 2) >= this.tokens.size()) return false;
        Token type = this.tokens.get(index);
        Token name = this.tokens.get(index + 1);
        boolean isFunction = this.tokens.get(index + 2).is("(");
        if (type.is("void") && isFunction) {
            if (entryPoints.contains(name.text()) && ((this.getConditionDepth(type.start()) > 0) || macros.contains(name.text()))) return true;
            if (entryPointMacros.contains(name.text())) return true;
        }
        if (!voidMacros.contains(type.text())) return false;
        if (entryPoints.contains(name.text()) && isFunction) return true;
        if (!name.is("(")) return false;
        int end = GlslLexer.findClosing(this.tokens, index + 1, "(", ")");
        return (end > (index + 1)) && this.containsAny(index + 2, end, entryPoints, entryPointMacros);
    }

    @NotNull
    private static List<Directive> findDirectives(@NotNull String code) {
        String masked = GlslLexer.maskComments(code);
        List<Directive> directives = new ArrayList<>();
        int lineStart = 0;
        while (lineStart < masked.length()) {
            int lineEnd = findLineEnd(masked, lineStart);
            int start = skipWhitespace(masked, lineStart, lineEnd);
            if ((start < lineEnd) && (masked.charAt(start) == '#')) {
                while ((lineEnd < masked.length()) && (lineEnd > lineStart) && (masked.charAt(lineEnd - 1) == '\\')) {
                    lineEnd = findLineEnd(masked, lineEnd + 1);
                }
                int nameStart = skipWhitespace(masked, start + 1, lineEnd);
                int nameEnd = nameStart;
                while ((nameEnd < lineEnd) && GlslLexer.isWordPart(masked.charAt(nameEnd))) nameEnd++;
                directives.add(new Directive(masked.substring(nameStart, nameEnd), start, lineEnd, masked.substring(nameEnd, lineEnd)));
            }
            lineStart = lineEnd + 1;
        }
        return directives;
    }

    private static int findLineEnd(@NotNull String text, int start) {
        int end = text.indexOf('\n', start);
        return (end < 0) ? text.length() : end;
    }

    private static int skipWhitespace(@NotNull String text, int start, int end) {
        int i = start;
        while ((i < end) && Character.isWhitespace(text.charAt(i))) i++;
        return i;
    }

    /**
     * True if the shader can't compile anyway, because of something like an {@code #if} without an {@code #endif}. The preprocessor gives the best error message for that.
     */
    private static boolean hasBrokenConditions(@NotNull List<Directive> directives) {
        // Contains if the condition already had its #else
        Deque<Boolean> openConditions = new ArrayDeque<>();
        for (Directive directive : directives) {
            switch (directive.name()) {
                case "if" -> {
                    if (directive.body().isBlank()) return true;
                    openConditions.push(false);
                }
                case "ifdef", "ifndef" -> {
                    if (GlslLexer.tokenize(directive.body()).stream().noneMatch(Token::isWord)) return true;
                    openConditions.push(false);
                }
                case "elif" -> {
                    if (openConditions.isEmpty() || openConditions.peek() || directive.body().isBlank()) return true;
                }
                case "else" -> {
                    if (openConditions.isEmpty() || openConditions.pop()) return true;
                    openConditions.push(true);
                }
                case "endif" -> {
                    if (openConditions.isEmpty()) return true;
                    openConditions.pop();
                }
            }
        }
        return !openConditions.isEmpty();
    }

    private int getConditionDepth(int position) {
        int depth = 0;
        for (Directive directive : this.directives) {
            if (directive.start() >= position) break;
            switch (directive.name()) {
                case "if", "ifdef", "ifndef" -> depth++;
                case "endif" -> depth = Math.max(0, depth - 1);
            }
        }
        return depth;
    }

    private boolean isInDirective(int position) {
        for (Directive directive : this.directives) {
            if (position < directive.start()) return false;
            if (position < directive.end()) return true;
        }
        return false;
    }

    @NotNull
    private List<Range> findUniforms() {
        List<Range> ranges = new ArrayList<>();
        int depth = 0;
        for (int i = 0; i < this.tokens.size(); i++) {
            Token token = this.tokens.get(i);
            if (this.isInDirective(token.start())) continue;
            if (token.is("{")) {
                depth++;
            } else if (token.is("}")) {
                depth = Math.max(0, depth - 1);
            } else if ((depth == 0) && token.is("uniform")) {
                int end = GlslUniformParser.findDeclarationEnd(this.tokens, i + 1);
                ranges.add(new Range(token.start(), (end < 0) ? this.code.length() : this.tokens.get(end).end()));
                if (end >= 0) i = end;
            }
        }
        return ranges;
    }

    @NotNull
    private Map<String, List<Macro>> findMacros() {
        Map<String, List<Macro>> macros = new HashMap<>();
        for (Directive directive : this.directives) {
            if (!directive.name().equals("define")) continue;
            Macro macro = Macro.parse(directive.body());
            if (macro != null) macros.computeIfAbsent(macro.name(), name -> new ArrayList<>()).add(macro);
        }
        return macros;
    }

    /**
     * Finds all macros that contain one of the words, also through other macros.
     */
    @NotNull
    private static Set<String> findMacrosFor(@NotNull Map<String, List<Macro>> macros, @NotNull Set<String> words) {
        Set<String> found = new HashSet<>();
        boolean changed;
        do {
            changed = false;
            for (Map.Entry<String, List<Macro>> entry : macros.entrySet()) {
                if (!found.contains(entry.getKey()) && entry.getValue().stream().anyMatch(macro -> macro.contains(words) || macro.contains(found))) {
                    changed = found.add(entry.getKey());
                }
            }
        } while (changed);
        return found;
    }

    /**
     * Works like {@link #findMacrosFor}, but ignores macros that only call something with such a name.
     */
    @NotNull
    private static Set<String> findEntryPointMacros(@NotNull Map<String, List<Macro>> macros, @NotNull Set<String> entryPoints) {
        Set<String> found = new HashSet<>();
        boolean changed;
        do {
            changed = false;
            for (Map.Entry<String, List<Macro>> entry : macros.entrySet()) {
                if (!found.contains(entry.getKey()) && entry.getValue().stream().anyMatch(macro -> macro.isEntryPoint(entryPoints) || macro.contains(found))) {
                    changed = found.add(entry.getKey());
                }
            }
        } while (changed);
        return found;
    }

    private boolean containsMacro(@NotNull Range range, @NotNull Set<String> macros) {
        for (Token token : this.tokens) {
            if (token.start() >= range.end()) return false;
            if ((token.start() >= range.start()) && macros.contains(token.text())) return true;
        }
        return false;
    }

    private boolean isAnyMacroUsed(@NotNull Set<String> macros) {
        if (macros.isEmpty()) return false;
        for (Token token : this.tokens) {
            if (macros.contains(token.text()) && !this.isInDirective(token.start())) return true;
        }
        return false;
    }

    private boolean containsAny(int startIndex, int endIndex, @NotNull Set<String> words, @NotNull Set<String> macros) {
        for (int i = startIndex; i < endIndex; i++) {
            String text = this.tokens.get(i).text();
            if (words.contains(text) || macros.contains(text)) return true;
        }
        return false;
    }

    /**
     * @param name The word after the {@code #}.
     * @param end The position after the last character. Includes all lines that continue the directive.
     * @param body Everything after the name.
     */
    private record Directive(@NotNull String name, int start, int end, @NotNull String body) {
    }

    /**
     * @param content All words the macro gets replaced with.
     */
    private record Macro(@NotNull String name, @NotNull Set<String> parameters, @NotNull Set<String> content) {

        @Nullable
        private static Macro parse(@NotNull String body) {
            int nameStart = 0;
            while ((nameStart < body.length()) && (Character.isWhitespace(body.charAt(nameStart)) || (body.charAt(nameStart) == '\\'))) nameStart++;
            if ((nameStart >= body.length()) || !GlslLexer.isWordStart(body.charAt(nameStart))) return null;
            int nameEnd = nameStart + 1;
            while ((nameEnd < body.length()) && GlslLexer.isWordPart(body.charAt(nameEnd))) nameEnd++;
            String name = body.substring(nameStart, nameEnd);
            Set<String> parameters = Set.of();
            int contentStart = nameEnd;
            // Only a bracket right behind the name starts the parameters. With a space in between, it belongs to the content.
            if ((nameEnd < body.length()) && (body.charAt(nameEnd) == '(')) {
                int parametersEnd = body.indexOf(')', nameEnd);
                if (parametersEnd < 0) return new Macro(name, Set.of(), Set.of());
                parameters = collectWords(body.substring(nameEnd + 1, parametersEnd));
                contentStart = parametersEnd + 1;
            }
            return new Macro(name, parameters, collectWords(body.substring(contentStart)));
        }

        @NotNull
        private static Set<String> collectWords(@NotNull String text) {
            Set<String> words = new HashSet<>();
            for (Token token : GlslLexer.tokenize(text)) {
                if (token.isWord()) words.add(token.text());
            }
            return words;
        }

        private boolean contains(@NotNull Set<String> words) {
            for (String word : this.content) {
                if (words.contains(word) && !this.parameters.contains(word)) return true;
            }
            return false;
        }

        private boolean isEntryPoint(@NotNull Set<String> entryPoints) {
            return this.content.stream().anyMatch(entryPoints::contains) && (this.content.contains("void") || (this.content.size() == 1));
        }

    }

}
