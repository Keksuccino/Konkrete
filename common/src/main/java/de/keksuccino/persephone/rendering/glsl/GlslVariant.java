package de.keksuccino.persephone.rendering.glsl;

import org.jetbrains.annotations.NotNull;

/**
 * One way to translate the code of a pass. There can be multiple ones, because it's not always clear in advance which one compiles.
 *
 * @param firstLine The line in the fragment code where the code of the pass starts.
 * @param lineCount How many lines the code of the pass has in there.
 * @param lineOffset What to add to a line in there to get the line in the original code.
 */
record GlslVariant(@NotNull Kind kind, @NotNull String vertexCode, @NotNull String fragmentCode, @NotNull GlslInterface shaderInterface, int firstLine, int lineCount, int lineOffset) {

    /**
     * Turns a line in the fragment code into the line that the author of the shader sees.
     */
    @NotNull
    GlslProblem toOriginalLine(@NotNull GlslProblem problem) {
        int line = problem.line() - this.firstLine + 1;
        if (line < 1) return new GlslProblem(0, problem.message());
        // Errors in the generated code after it always mean that something in the original code never ends, for example because of a missing bracket
        return new GlslProblem(Math.min(line, this.lineCount) + this.lineOffset, problem.message());
    }

    enum Kind {
        /** Calls {@code mainImage}. */
        SHADERTOY,
        /** Has a {@code main} that writes into its own {@code out vec4}. */
        OWN_OUTPUT,
        /** Has a {@code main} that writes into {@code gl_FragColor}, which doesn't exist anymore, so it gets replaced. */
        FRAG_COLOR
    }

}
