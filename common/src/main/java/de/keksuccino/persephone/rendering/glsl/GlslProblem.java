package de.keksuccino.persephone.rendering.glsl;

import org.jetbrains.annotations.NotNull;

/**
 * An error in the code of a pass, before it's known which pass the code belongs to.
 *
 * @param line 0 if unknown.
 */
record GlslProblem(int line, @NotNull String message) {

    @NotNull
    @Override
    public String toString() {
        return ((this.line > 0) ? ("Line " + this.line + ": ") : "") + this.message;
    }

}
