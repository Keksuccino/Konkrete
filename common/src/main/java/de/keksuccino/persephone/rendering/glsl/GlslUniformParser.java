package de.keksuccino.persephone.rendering.glsl;

import de.keksuccino.persephone.rendering.glsl.GlslLexer.Range;
import de.keksuccino.persephone.rendering.glsl.GlslLexer.Token;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Finds the {@code uniform} declarations in the code of a shader. The code must not contain declarations that come out of macros, see {@link GlslDirectives}.
 */
final class GlslUniformParser {

    private static final Set<String> IGNORED_QUALIFIERS = Set.of("highp", "mediump", "lowp", "coherent", "volatile", "restrict", "readonly", "writeonly", "precise");

    private final String code;
    private final List<Token> tokens;

    private GlslUniformParser(@NotNull String code, @NotNull List<Token> tokens) {
        this.code = code;
        this.tokens = tokens;
    }

    /**
     * @throws GlslSyntaxException With the lines of the given code.
     */
    @NotNull
    static List<Declaration> parse(@NotNull String code) throws GlslSyntaxException {
        return new GlslUniformParser(code, GlslLexer.tokenize(code)).parse();
    }

    @NotNull
    private List<Declaration> parse() throws GlslSyntaxException {
        List<Declaration> declarations = new ArrayList<>();
        int depth = 0;
        for (int i = 0; i < this.tokens.size(); i++) {
            Token token = this.tokens.get(i);
            if (token.is("{")) {
                depth++;
            } else if (token.is("}")) {
                depth = Math.max(0, depth - 1);
            } else if ((depth == 0) && token.is("uniform") && !GlslLexer.isInDirective(this.code, token.start())) {
                int end = findDeclarationEnd(this.tokens, i + 1);
                if (end < 0) throw this.error(token, "The declaration of the uniform has no ';' at its end.");
                Range range = new Range(findLayoutStart(this.tokens, i), this.tokens.get(end).end());
                declarations.add(this.parseDeclaration(token, this.tokens.subList(i + 1, end), range));
                i = end;
            }
        }
        return declarations;
    }

    @NotNull
    private Declaration parseDeclaration(@NotNull Token start, @NotNull List<Token> tokens, @NotNull Range range) throws GlslSyntaxException {
        int line = this.getLine(start);
        int i = 0;
        while ((i < tokens.size()) && IGNORED_QUALIFIERS.contains(tokens.get(i).text())) i++;
        if ((i >= tokens.size()) || !tokens.get(i).isWord()) throw this.error(start, "The uniform has no type.");
        String type = tokens.get(i++).text();
        if ((i < tokens.size()) && tokens.get(i).is("{")) throw this.error(start, "The uniform block '" + type + "' is not supported. Declare its content as normal uniforms.");
        if (type.startsWith("image") || type.startsWith("iimage") || type.startsWith("uimage") || type.equals("atomic_uint")) {
            throw this.error(start, "Uniforms with the type " + type + " are not supported.");
        }
        List<Variable> variables = new ArrayList<>();
        while (i < tokens.size()) {
            Token name = tokens.get(i++);
            if (!name.isWord()) throw this.error(start, "The uniform with the type " + type + " has no name.");
            int arrayLength = 0;
            if ((i < tokens.size()) && tokens.get(i).is("[")) {
                arrayLength = this.parseArrayLength(name, tokens, i + 1);
                i += 3;
            }
            variables.add(new Variable(name.text(), arrayLength));
            if (i >= tokens.size()) break;
            if (!tokens.get(i++).is(",")) throw this.error(name, "The declaration of the uniform '" + name.text() + "' is not supported. Uniforms can't have a default value.");
        }
        return new Declaration(type, List.copyOf(variables), range, line);
    }

    private int parseArrayLength(@NotNull Token name, @NotNull List<Token> tokens, int index) throws GlslSyntaxException {
        if (((index + 1) < tokens.size()) && tokens.get(index + 1).is("]")) {
            try {
                int length = Integer.parseInt(tokens.get(index).text());
                if (length > 0) return length;
            } catch (NumberFormatException ignored) {
            }
        }
        throw this.error(name, "The length of the uniform array '" + name.text() + "' has to be a whole number above 0.");
    }

    /**
     * @return The index of the semicolon, or -1 if there is none.
     */
    static int findDeclarationEnd(@NotNull List<Token> tokens, int startIndex) {
        int depth = 0;
        for (int i = startIndex; i < tokens.size(); i++) {
            Token token = tokens.get(i);
            if (token.is("{")) {
                depth++;
            } else if (token.is("}")) {
                depth--;
            } else if (token.is(";") && (depth == 0)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * @return The position where the declaration with the given keyword starts, including a {@code layout(...)} in front of it.
     */
    static int findLayoutStart(@NotNull List<Token> tokens, int keywordIndex) {
        int start = tokens.get(keywordIndex).start();
        if ((keywordIndex < 3) || !tokens.get(keywordIndex - 1).is(")")) return start;
        int depth = 0;
        for (int i = keywordIndex - 1; i > 0; i--) {
            Token token = tokens.get(i);
            if (token.is(")")) {
                depth++;
            } else if (token.is("(") && (--depth == 0)) {
                return tokens.get(i - 1).is("layout") ? tokens.get(i - 1).start() : start;
            }
        }
        return start;
    }

    private int getLine(@NotNull Token token) {
        return GlslLexer.countLineBreaks(this.code, token.start()) + 1;
    }

    @NotNull
    private GlslSyntaxException error(@NotNull Token token, @NotNull String message) {
        return new GlslSyntaxException(List.of(new GlslProblem(this.getLine(token), message)));
    }

    /**
     * @param range Where the whole declaration is in the code.
     */
    record Declaration(@NotNull String type, @NotNull List<Variable> variables, @NotNull Range range, int line) {

        boolean isSampler() {
            return this.type.contains("sampler");
        }

    }

    /**
     * @param arrayLength 0 if it's no array.
     */
    record Variable(@NotNull String name, int arrayLength) {
    }

}
