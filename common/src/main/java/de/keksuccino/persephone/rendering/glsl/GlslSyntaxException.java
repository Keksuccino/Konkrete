package de.keksuccino.persephone.rendering.glsl;

import org.jetbrains.annotations.NotNull;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Code that can't get translated for the renderer of Minecraft. The lines of the problems belong to the code as its author wrote it.
 */
final class GlslSyntaxException extends Exception {

    private final List<GlslProblem> problems;

    GlslSyntaxException(@NotNull List<GlslProblem> problems) {
        super(problems.stream().map(GlslProblem::toString).collect(Collectors.joining("\n")));
        this.problems = List.copyOf(problems);
    }

    @NotNull
    List<GlslProblem> getProblems() {
        return this.problems;
    }

}
