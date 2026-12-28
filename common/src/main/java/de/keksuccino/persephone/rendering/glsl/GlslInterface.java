package de.keksuccino.persephone.rendering.glsl;

import de.keksuccino.persephone.rendering.glsl.GlslLexer.Range;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Everything that goes into a shader from the outside. Minecraft only supports samplers and blocks of uniforms, so all uniforms from the code move into one block together with the built-in ones.
 *
 * @param code The code without its uniforms. All lines stay where they are.
 * @param uniforms The uniforms that need a value from outside of the renderer.
 * @param size The size of the uniform block in bytes.
 * @param samplers The names of all samplers the code uses. Unused ones are not in here, so they don't need a texture.
 */
record GlslInterface(@NotNull String code, @NotNull String blockName, @NotNull String blockDeclaration, @NotNull String samplerDeclarations, @NotNull List<GlslUniform> uniforms, int size, @NotNull List<String> samplers) {

    static final List<String> CHANNELS = List.of("iChannel0", "iChannel1", "iChannel2", "iChannel3");

    /** All GPUs support at least this size. With more, a shader could work on one PC and fail on another one. */
    private static final int MAX_SIZE = 16 * 1024;

    /**
     * @param cornerRadii Adds the uniform for the round corners. It's always the last one, so all other uniforms have the same position with and without it.
     * @throws GlslSyntaxException With the lines of the given code.
     */
    @NotNull
    static GlslInterface extract(@NotNull String code, @NotNull GlslEnvironment environment, boolean cornerRadii) throws GlslSyntaxException {
        List<GlslUniformParser.Declaration> declarations = GlslUniformParser.parse(code);
        Builder builder = new Builder(environment);
        List<Range> ranges = new ArrayList<>(declarations.size());
        for (GlslUniformParser.Declaration declaration : declarations) {
            ranges.add(declaration.range());
            for (GlslUniformParser.Variable variable : declaration.variables()) {
                if (declaration.isSampler()) {
                    builder.addSampler(declaration, variable);
                } else {
                    builder.addUniform(declaration, variable);
                }
            }
        }
        if (!builder.problems.isEmpty()) throw new GlslSyntaxException(builder.problems);
        return builder.build(GlslLexer.blank(code, ranges), cornerRadii);
    }

    @NotNull
    static String getCornerRadiiName(@NotNull GlslEnvironment environment) {
        return environment.getInternalName("CornerRadii");
    }

    /**
     * The position of the uniform for the round corners in the uniform block. Only exists if the interface got created with it.
     */
    int getCornerRadiiOffset() {
        return this.size - 16;
    }

    private static final class Builder {

        private final GlslEnvironment environment;
        private final Map<String, GlslUniform> uniforms = new LinkedHashMap<>();
        private final Set<String> declaredNames = new LinkedHashSet<>();
        private final Set<String> samplers = new LinkedHashSet<>(CHANNELS);
        private final List<GlslProblem> problems = new ArrayList<>();
        private int end;

        private Builder(@NotNull GlslEnvironment environment) {
            this.environment = environment;
            this.end = environment.getUniformsEnd();
        }

        private void addSampler(@NotNull GlslUniformParser.Declaration declaration, @NotNull GlslUniformParser.Variable variable) {
            if (!declaration.type().equals("sampler2D")) {
                this.addProblem(declaration, "The sampler '" + variable.name() + "' has the type " + declaration.type() + ", but only sampler2D is supported.");
            } else if (variable.arrayLength() > 0) {
                this.addProblem(declaration, "The sampler '" + variable.name() + "' is an array, which is not supported.");
            } else if (this.addName(declaration, variable.name())) {
                this.samplers.add(variable.name());
            }
        }

        private void addUniform(@NotNull GlslUniformParser.Declaration declaration, @NotNull GlslUniformParser.Variable variable) {
            String name = variable.name();
            if (!this.addName(declaration, name)) return;
            if (CHANNELS.contains(name)) {
                this.addProblem(declaration, "'" + name + "' has to be a sampler2D.");
                return;
            }
            GlslUniform uniform;
            try {
                uniform = new GlslUniform(declaration.type(), name, variable.arrayLength(), this.end);
            } catch (IllegalArgumentException ex) {
                this.addProblem(declaration, ex.getMessage());
                return;
            }
            GlslUniform existing = this.environment.getUniform(name);
            if (existing != null) {
                if (this.isInternalName(name)) {
                    this.addProblem(declaration, "The name '" + name + "' is reserved.");
                } else if (!existing.hasSameTypeAs(uniform)) {
                    this.addProblem(declaration, "The uniform has to be declared as '" + existing.toCode() + "'.");
                }
                return;
            }
            if (Math.ceilDiv(uniform.getEnd(), 16L) * 16L > MAX_SIZE) {
                this.addProblem(declaration, "The uniform '" + name + "' doesn't fit anymore. All uniforms together can only have " + MAX_SIZE + " bytes.");
                return;
            }
            this.uniforms.put(name, uniform);
            this.end = (int)uniform.getEnd();
        }

        private boolean isInternalName(@NotNull String name) {
            for (GlslBuiltIn builtIn : GlslBuiltIn.values()) {
                if (builtIn.isInternal() && this.environment.getName(builtIn).equals(name)) return true;
            }
            return false;
        }

        private boolean addName(@NotNull GlslUniformParser.Declaration declaration, @NotNull String name) {
            if (this.declaredNames.add(name)) return true;
            this.addProblem(declaration, "The uniform '" + name + "' gets declared more than once.");
            return false;
        }

        private void addProblem(@NotNull GlslUniformParser.Declaration declaration, @NotNull String message) {
            this.problems.add(new GlslProblem(declaration.line(), message));
        }

        @NotNull
        private GlslInterface build(@NotNull String code, boolean cornerRadii) {
            StringBuilder block = new StringBuilder("layout(std140) uniform ").append(this.environment.getUniformBlockName()).append(" {\n").append(this.environment.getUniformsCode());
            for (GlslUniform uniform : this.uniforms.values()) {
                block.append("    ").append(uniform.toCode()).append('\n');
            }
            int size = Math.ceilDiv(this.end, 16) * 16;
            if (cornerRadii) {
                block.append("    vec4 ").append(getCornerRadiiName(this.environment)).append(";\n");
                size += 16;
            }
            block.append("};\n");

            String maskedCode = GlslLexer.maskComments(code);
            List<String> usedSamplers = new ArrayList<>();
            StringBuilder samplers = new StringBuilder();
            for (String sampler : this.samplers) {
                if (!GlslLexer.containsWord(maskedCode, sampler)) continue;
                usedSamplers.add(sampler);
                samplers.append("uniform sampler2D ").append(sampler).append(";\n");
            }

            List<GlslUniform> uniforms = new ArrayList<>(this.environment.getOwnUniforms());
            uniforms.addAll(this.uniforms.values());
            return new GlslInterface(code, this.environment.getUniformBlockName(), block.toString(), samplers.toString(), List.copyOf(uniforms), size, List.copyOf(usedSamplers));
        }

    }

}
