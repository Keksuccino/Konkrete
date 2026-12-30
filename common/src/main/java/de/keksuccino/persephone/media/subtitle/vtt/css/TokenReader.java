package de.keksuccino.persephone.media.subtitle.vtt.css;

import de.keksuccino.persephone.media.subtitle.vtt.css.CssToken.Type;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayDeque;
import java.util.List;

/**
 * Goes through a part of the tokens of a style sheet.
 */
final class TokenReader {

    private static final CssToken END = new CssToken(Type.END, "");

    private final List<CssToken> tokens;
    private final int start;
    private final int end;
    private int position;

    TokenReader(@NotNull List<CssToken> tokens) {
        this(tokens, 0, tokens.size());
    }

    private TokenReader(@NotNull List<CssToken> tokens, int start, int end) {
        this.tokens = tokens;
        this.start = start;
        this.end = end;
        this.position = start;
    }

    /**
     * The next token, without going on. {@link Type#END} behind the last one.
     */
    @NotNull
    CssToken peek() {
        return (this.position < this.end) ? this.tokens.get(this.position) : END;
    }

    @NotNull
    CssToken next() {
        CssToken token = this.peek();
        if (this.position < this.end) this.position++;
        return token;
    }

    void skipSpaces() {
        while (this.peek().is(Type.SPACE)) this.position++;
    }

    @NotNull
    CssToken nextAfterSpaces() {
        this.skipSpaces();
        return this.next();
    }

    boolean isAtEnd() {
        return this.position == this.end;
    }

    /**
     * If nothing but spaces is left.
     */
    boolean isFinished() {
        this.skipSpaces();
        return this.isAtEnd();
    }

    /**
     * Goes back to the first token.
     */
    void restart() {
        this.position = this.start;
    }

    int getPosition() {
        return this.position;
    }

    void setPosition(int position) {
        this.position = position;
    }

    /**
     * A reader for all tokens between a position and the current one.
     */
    @NotNull
    TokenReader since(int position) {
        return new TokenReader(this.tokens, position, this.position);
    }

    /**
     * Reads the content of a block or a function, and goes on behind its closing bracket. A missing bracket is at the end.
     *
     * @param opening The token that opened it, which got read already.
     */
    @NotNull
    TokenReader readBlock(@NotNull CssToken opening) {
        int start = this.position;
        this.skipBlock(opening);
        boolean closed = (this.position > start) && (this.tokens.get(this.position - 1).type() == getClosing(opening.type()));
        return new TokenReader(this.tokens, start, closed ? (this.position - 1) : this.position);
    }

    @NotNull
    private static Type getClosing(@NotNull Type opening) {
        return switch (opening) {
            case OPEN_SQUARE -> Type.CLOSE_SQUARE;
            case OPEN_CURLY -> Type.CLOSE_CURLY;
            default -> Type.CLOSE_ROUND;
        };
    }

    /**
     * Goes behind the bracket that closes a block. Brackets inside of it always belong together in pairs, others mean nothing.
     */
    private void skipBlock(@NotNull CssToken opening) {
        // The closing brackets that are still missing, with the innermost one at the end
        ArrayDeque<Type> missing = new ArrayDeque<>();
        missing.push(getClosing(opening.type()));
        while (!missing.isEmpty() && !this.isAtEnd()) {
            CssToken token = this.next();
            if (token.opensBlock()) {
                missing.push(getClosing(token.type()));
            } else if (token.type() == missing.peek()) {
                missing.pop();
            }
        }
    }

    /**
     * Reads everything up to a token of a type that isn't inside of any block, or up to the end. The token itself stays the next one.
     */
    @NotNull
    TokenReader readUntil(@NotNull Type type) {
        int start = this.position;
        while (!this.isAtEnd() && !this.peek().is(type)) {
            CssToken token = this.next();
            if (token.opensBlock()) this.skipBlock(token);
        }
        return this.since(start);
    }

}
