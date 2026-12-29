package de.keksuccino.persephone.rendering.glsl;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.function.Function;

/**
 * The result of trying to compile all variants that {@link GlslTranslator} makes of the code of a pass: the first one that compiles, or the errors if none of them does.
 *
 * @param variant NULL if none of them compiles.
 * @param problems Empty if there is a variant. Otherwise the errors of the first one, or the reason why the code has no variants, with the lines of the original code. The first variant
 * is the most likely one. The other ones only exist for a few special shaders, so their errors would just be confusing.
 */
record GlslSelection(@Nullable GlslVariant variant, @NotNull List<GlslProblem> problems) {

    /**
     * @param compiler Returns the errors of a variant with the lines of the original code, or an empty list if it works.
     */
    @NotNull
    static GlslSelection select(@NotNull String source, @NotNull GlslMode mode, @NotNull GlslEnvironment environment, @NotNull GlslTarget target, @NotNull Function<GlslVariant, List<GlslProblem>> compiler) {
        List<GlslVariant> variants;
        try {
            variants = GlslTranslator.translate(source, mode, environment, target);
        } catch (GlslSyntaxException ex) {
            return new GlslSelection(null, ex.getProblems());
        }
        if (variants.isEmpty()) return new GlslSelection(null, List.of(new GlslProblem(0, getMissingFunctionMessage(mode))));
        List<GlslProblem> firstProblems = null;
        for (GlslVariant variant : variants) {
            List<GlslProblem> problems = compiler.apply(variant);
            if (problems.isEmpty()) return new GlslSelection(variant, List.of());
            if (firstProblems == null) firstProblems = problems;
        }
        return new GlslSelection(null, firstProblems);
    }

    /**
     * Only checks the fragment code, because the vertex code is always the same, except for the uniforms, and the fragment code has these too.
     */
    @NotNull
    static List<GlslProblem> check(@NotNull GlslVariant variant) {
        return GlslCompiler.check(variant.fragmentCode()).stream().map(variant::toOriginalLine).distinct().toList();
    }

    @NotNull
    private static String getMissingFunctionMessage(@NotNull GlslMode mode) {
        return switch (mode) {
            case SHADERTOY -> "The code needs the function 'void mainImage(out vec4 color, in vec2 position)'.";
            case MAIN -> "The code needs the function 'void main()'.";
            case AUTO, AUTO_PREFER_MAIN -> "The code needs the function 'void mainImage(out vec4 color, in vec2 position)' or 'void main()'.";
        };
    }

}
