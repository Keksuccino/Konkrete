package de.keksuccino.persephone.rendering.glsl;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.ShaderSource;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.BlendFactor;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.api.pipeline.UniformType;
import net.minecraft.resources.Identifier;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * The compiled code of a pass, or its errors. Shared by all shaders with the same code, see {@link GlslPrograms}.
 */
final class GlslProgram implements AutoCloseable {

    private static final Logger LOGGER = LogManager.getLogger();
    /** The alpha of the screen gets replaced instead of blended, which existing shaders rely on. */
    private static final BlendFunction BLENDING = new BlendFunction(BlendFactor.SRC_ALPHA, BlendFactor.ONE_MINUS_SRC_ALPHA, BlendFactor.ONE, BlendFactor.ZERO);

    private static int nextId;

    private final RenderPassLayout renderPassLayout;
    @Nullable
    private final GlslInterface shaderInterface;
    private final List<GlslProblem> problems;
    @Nullable
    private CompiledRenderPipeline pipeline;
    private boolean closed;
    private int unusedChecks;

    private GlslProgram(@NotNull Key key) {
        this.renderPassLayout = RenderPassLayout.simple("GLSL shader", key.format());
        GlslSelection selection;
        try {
            selection = GlslSelection.select(key.source(), key.mode(), key.environment(), key.target(), variant -> {
                List<GlslProblem> problems = GlslSelection.check(variant);
                return problems.isEmpty() ? this.compilePipeline(variant, key.target()) : problems;
            });
        } catch (RuntimeException ex) {
            LOGGER.error("[PERSEPHONE] Failed to compile a GLSL shader!", ex);
            selection = new GlslSelection(null, List.of(new GlslProblem(0, "The shader failed to compile: " + ex)));
        }
        this.problems = selection.problems();
        this.shaderInterface = (selection.variant() != null) ? selection.variant().shaderInterface() : null;
        if (!this.problems.isEmpty()) {
            LOGGER.warn("[PERSEPHONE] A GLSL shader has errors:\n{}", this.problems.stream().map(GlslProblem::toString).collect(Collectors.joining("\n")));
        }
    }

    /**
     * Compiles the code, which can take a while. Never fails, see {@link #getProblems()}.
     */
    @NotNull
    static GlslProgram compile(@NotNull Key key) {
        RenderSystem.assertOnRenderThread();
        return new GlslProgram(key);
    }

    @NotNull
    private List<GlslProblem> compilePipeline(@NotNull GlslVariant variant, @NotNull GlslTarget target) {
        Identifier id = Identifier.fromNamespaceAndPath("persephone", "glsl/" + (nextId++));
        RenderPipeline renderPipeline = createPipeline(id, variant.shaderInterface(), target);
        // Minecraft doesn't throw exceptions for shaders that don't compile, it only logs them
        this.pipeline = RenderSystem.getPipelineBuilder().compilePipeline(renderPipeline, this.renderPassLayout.subpass(0), new VariantSource(variant)).finishCompile();
        return (this.pipeline != null) ? List.of() : List.of(new GlslProblem(0, "The driver of the GPU can't compile the shader. The log of the game contains the details."));
    }

    @NotNull
    static RenderPipeline createPipeline(@NotNull Identifier id, @NotNull GlslInterface shaderInterface, @NotNull GlslTarget target) {
        BindGroupLayout.Builder uniforms = BindGroupLayout.builder().withUniform(shaderInterface.blockName(), UniformType.UNIFORM_BUFFER);
        for (String sampler : shaderInterface.samplers()) {
            uniforms.withUniform(sampler, UniformType.COMBINED_IMAGE_SAMPLER);
        }
        return RenderPipeline.builder()
                .withLocation(id)
                .withVertexShader(id)
                .withFragmentShader(id)
                .withBindGroupLayout(uniforms.build())
                .withColorTargetState(new ColorTargetState(target.usesBlending() ? Optional.of(BLENDING) : Optional.empty(), ColorTargetState.WRITE_ALL))
                .withCull(false)
                .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                .build();
    }

    @NotNull
    List<GlslProblem> getProblems() {
        return this.problems;
    }

    /**
     * NULL if the code has errors or if the program is closed.
     */
    @Nullable
    CompiledRenderPipeline getPipeline() {
        return this.pipeline;
    }

    /**
     * NULL if the code has errors.
     */
    @Nullable
    GlslInterface getInterface() {
        return this.shaderInterface;
    }

    @NotNull
    RenderPassLayout getRenderPassLayout() {
        return this.renderPassLayout;
    }

    boolean isClosed() {
        return this.closed;
    }

    void markUsed() {
        this.unusedChecks = 0;
    }

    /**
     * Has to get called again and again.
     *
     * @return If the program didn't get used since the given number of calls.
     */
    boolean isUnusedSince(int checks) {
        return ++this.unusedChecks > checks;
    }

    @Override
    public void close() {
        this.closed = true;
        if (this.pipeline != null) {
            this.pipeline.close();
            this.pipeline = null;
        }
    }

    /**
     * Everything that decides about the result.
     *
     * @param format The format of the texture that the pass renders into.
     */
    record Key(@NotNull String source, @NotNull GlslMode mode, @NotNull GlslEnvironment environment, @NotNull GlslTarget target, @NotNull GpuFormat format) {
    }

    private record VariantSource(@NotNull GlslVariant variant) implements ShaderSource {

        @Override
        @NotNull
        public String getShader(@NotNull Identifier id, @NotNull ShaderType type) {
            return (type == ShaderType.VERTEX) ? this.variant.vertexCode() : this.variant.fragmentCode();
        }

        @Override
        @Nullable
        public CachedIncludeSource getInclude(@NotNull Identifier id) {
            return null;
        }

        @Override
        public void close() {
        }

    }

}
