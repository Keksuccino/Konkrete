package de.keksuccino.persephone.rendering.glsl;

import org.jetbrains.annotations.NotNull;

/**
 * Something that is wrong with the code of a shader. The message is for the author of the shader, so it's always in English, like the messages of every other compiler.
 *
 * @param line The line in the code of the pass, starting with 1. 0 if the error belongs to no line.
 */
public record GlslError(@NotNull GlslPass pass, int line, @NotNull String message) {

    /**
     * Looks like {@code Buffer A, line 12: 'speed' : undeclared identifier}.
     */
    @NotNull
    @Override
    public String toString() {
        return this.pass.getDisplayName() + ((this.line > 0) ? (", line " + this.line) : "") + ": " + this.message;
    }

}
