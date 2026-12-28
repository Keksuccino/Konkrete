package de.keksuccino.persephone.rendering.blur;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.BlendFactor;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.renderer.DynamicGpuDataStorage;
import net.minecraft.client.renderer.DynamicGpuDataStorageMapped;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector4f;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Supplier;

/**
 * The part of the blur that runs on the GPU: samples the framebuffer down, blurs the deepest level with a Gaussian, and blends it back into the framebuffer. {@link BlurKernel} decides what of that is
 * needed, and {@link BlurPlan} for which texels.
 *
 * <p>The levels have half-float colors, because 8 bits per channel would show steps in smooth gradients. They get created when a blur needs them for the first time, and again when the window has
 * a new size.</p>
 */
final class BlurPasses implements AutoCloseable {

    private static final GpuFormat LEVEL_FORMAT = GpuFormat.RGBA16_FLOAT;
    static final RenderPassLayout LEVEL_LAYOUT = RenderPassLayout.simple("Persephone blur level", LEVEL_FORMAT);
    private static final String BACKGROUND_SAMPLER = "BackgroundSampler";
    private static final String BLUR_SAMPLER = "BlurSampler";
    private static final String GAUSSIAN_INFO = "GaussianInfo";
    private static final String COMPOSITE_INFO = "CompositeInfo";
    private static final Supplier<String> DOWNSAMPLE_LABEL = () -> "Persephone blur downsample";
    private static final Supplier<String> HORIZONTAL_LABEL = () -> "Persephone blur horizontal";
    private static final Supplier<String> VERTICAL_LABEL = () -> "Persephone blur vertical";
    private static final Supplier<String> COMPOSITE_LABEL = () -> "Persephone blur composite";

    static final RenderPipeline DOWNSAMPLE_PIPELINE = pipeline("blur_downsample")
            .withColorTargetState(ColorTargetState.DEFAULT)
            .withBindGroupLayout(BindGroupLayout.builder().withUniform(BACKGROUND_SAMPLER, UniformType.COMBINED_IMAGE_SAMPLER).build())
            .build();
    static final RenderPipeline GAUSSIAN_PIPELINE = pipeline("blur_gaussian")
            .withColorTargetState(ColorTargetState.DEFAULT)
            .withBindGroupLayout(BindGroupLayout.builder().withUniform(BLUR_SAMPLER, UniformType.COMBINED_IMAGE_SAMPLER).withUniform(GAUSSIAN_INFO, UniformType.UNIFORM_BUFFER).build())
            .withShaderDefine("MAX_TAPS", BlurKernel.MAX_TAPS)
            .build();
    // The shader returns premultiplied colors. The alpha channel of the framebuffer stays as it is.
    static final RenderPipeline COMPOSITE_PIPELINE = pipeline("blur_composite")
            .withColorTargetState(new ColorTargetState(Optional.of(new BlendFunction(BlendFactor.ONE, BlendFactor.ONE_MINUS_SRC_ALPHA, BlendFactor.ZERO, BlendFactor.ONE)), ColorTargetState.WRITE_COLOR))
            .withBindGroupLayout(BindGroupLayout.builder().withUniform(BLUR_SAMPLER, UniformType.COMBINED_IMAGE_SAMPLER).withUniform(COMPOSITE_INFO, UniformType.UNIFORM_BUFFER).build())
            .withShaderDefine("MAX_CLIP_EDGES", BlurUniforms.MAX_CLIP_EDGES)
            .build();

    // Index 0 stays empty, level 1 has half the resolution of the framebuffer
    private final TextureTarget[] levels = new TextureTarget[BlurKernel.MAX_LEVELS + 1];
    // The Gaussian needs a second texture, because a pass can't read the one it writes
    private final TextureTarget[] scratchLevels = new TextureTarget[BlurKernel.MAX_LEVELS + 1];
    private final DynamicGpuDataStorage<DynamicGpuDataStorage.DynamicGpuData> uniforms = new DynamicGpuDataStorageMapped<>("Persephone blur UBO", BlurUniforms.MAX_SIZE, GpuBuffer.USAGE_UNIFORM, 16);
    @Nullable
    private TextureTarget emptyTexture;
    private int targetWidth;
    private int targetHeight;

    @NotNull
    private static RenderPipeline.Builder pipeline(@NotNull String name) {
        return RenderPipeline.builder()
                .withLocation(Identifier.fromNamespaceAndPath("persephone", "pipeline/" + name))
                .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                .withVertexShader("core/screentriangle")
                .withFragmentShader(Identifier.fromNamespaceAndPath("persephone", "post/" + name));
    }

    void render(@NotNull RenderTarget target, @NotNull BlurPlan plan, @NotNull BlurArea area, double guiScale) {
        GpuTextureView targetView = Objects.requireNonNull(target.getColorTextureView());
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        GpuSampler sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        BlurKernel kernel = plan.kernel();
        GpuTextureView blurView = kernel.hasBlur() ? this.renderBlur(encoder, targetView, target.width, target.height, sampler, plan) : this.getEmptyTexture();

        GpuBufferSlice info = this.uniforms.writeData(new BlurUniforms.Composite(area, kernel, guiScale, target.width, target.height));
        BlurPlan.Region region = plan.composite();
        // The same layout as the passes of the GUI renderer
        try (RenderPass pass = beginPass(encoder, COMPOSITE_LABEL, RenderPassLayouts.COLOR_ONLY, targetView, region, COMPOSITE_PIPELINE)) {
            pass.setUniform(BLUR_SAMPLER, blurView, sampler);
            pass.setUniform(COMPOSITE_INFO, info);
            pass.draw(3, 1, 0, 0);
        }
    }

    /**
     * @return the deepest level, blurred
     */
    @NotNull
    private GpuTextureView renderBlur(@NotNull CommandEncoder encoder, @NotNull GpuTextureView targetView, int targetWidth, int targetHeight, @NotNull GpuSampler sampler, @NotNull BlurPlan plan) {
        if ((targetWidth != this.targetWidth) || (targetHeight != this.targetHeight)) {
            this.closeLevels();
            this.targetWidth = targetWidth;
            this.targetHeight = targetHeight;
        }

        BlurKernel kernel = plan.kernel();
        GpuTextureView view = targetView;
        for (int level = 1; level <= kernel.level(); level++) {
            GpuTextureView levelView = this.getLevel(this.levels, level);
            try (RenderPass pass = beginPass(encoder, DOWNSAMPLE_LABEL, LEVEL_LAYOUT, levelView, plan.downsample(level), DOWNSAMPLE_PIPELINE)) {
                pass.setUniform(BACKGROUND_SAMPLER, view, sampler);
                pass.draw(3, 1, 0, 0);
            }
            view = levelView;
        }
        if (kernel.taps() > 0) {
            GpuTextureView scratchView = this.getLevel(this.scratchLevels, kernel.level());
            this.renderGaussian(encoder, HORIZONTAL_LABEL, scratchView, view, sampler, plan.horizontal(), new BlurUniforms.Gaussian(1.0F, 0.0F, kernel));
            this.renderGaussian(encoder, VERTICAL_LABEL, view, scratchView, sampler, plan.vertical(), new BlurUniforms.Gaussian(0.0F, 1.0F, kernel));
        }
        return view;
    }

    private void renderGaussian(@NotNull CommandEncoder encoder, @NotNull Supplier<String> label, @NotNull GpuTextureView output, @NotNull GpuTextureView input, @NotNull GpuSampler sampler, @NotNull BlurPlan.Region region, @NotNull BlurUniforms.Gaussian uniforms) {
        GpuBufferSlice info = this.uniforms.writeData(uniforms);
        try (RenderPass pass = beginPass(encoder, label, LEVEL_LAYOUT, output, region, GAUSSIAN_PIPELINE)) {
            pass.setUniform(BLUR_SAMPLER, input, sampler);
            pass.setUniform(GAUSSIAN_INFO, info);
            pass.draw(3, 1, 0, 0);
        }
    }

    /**
     * Every pass draws one triangle that covers the whole output, and the region cuts it. The render area does the same as the scissor, but also keeps GPUs that work in tiles from loading and storing
     * the whole texture for a small region.
     */
    @NotNull
    private static RenderPass beginPass(@NotNull CommandEncoder encoder, @NotNull Supplier<String> label, @NotNull RenderPassLayout layout, @NotNull GpuTextureView output, @NotNull BlurPlan.Region region, @NotNull RenderPipeline pipeline) {
        RenderPass.RenderArea renderArea = new RenderPass.RenderArea(region.x(), region.y(), region.width(), region.height());
        RenderPass pass = encoder.createRenderPass(label, layout, output, Optional.empty(), null, OptionalDouble.empty(), renderArea);
        pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline, pass.activeSubpass()));
        pass.enableScissor(region.x(), region.y(), region.width(), region.height());
        return pass;
    }

    @NotNull
    private GpuTextureView getLevel(@NotNull TextureTarget[] levels, int level) {
        TextureTarget target = levels[level];
        if (target == null) {
            String name = (levels == this.levels) ? "Persephone blur level " : "Persephone blur scratch level ";
            target = createTexture(name + level, BlurPlan.levelSize(this.targetWidth, level), BlurPlan.levelSize(this.targetHeight, level));
            levels[level] = target;
        }
        return Objects.requireNonNull(target.getColorTextureView());
    }

    /**
     * The composite pass always needs a texture, even if there is no blur it could sample.
     */
    @NotNull
    private GpuTextureView getEmptyTexture() {
        if (this.emptyTexture == null) this.emptyTexture = createTexture("Persephone blur empty", 1, 1);
        return Objects.requireNonNull(this.emptyTexture.getColorTextureView());
    }

    @NotNull
    private static TextureTarget createTexture(@NotNull String label, int width, int height) {
        TextureTarget texture = new TextureTarget(label, width, height, LEVEL_FORMAT, null);
        // New textures can contain anything, also NaN. Bilinear sampling spreads NaN even from texels with a weight of 0, so the texels around the regions of the plan must never contain it.
        RenderSystem.getDevice().createCommandEncoder().clearColorTexture(Objects.requireNonNull(texture.getColorTexture()), new Vector4f());
        return texture;
    }

    /**
     * Has to run once after every frame that rendered a blur, otherwise the uniform buffer grows forever.
     */
    void endFrame() {
        this.uniforms.endFrame();
    }

    private void closeLevels() {
        for (int i = 0; i < this.levels.length; i++) {
            if (this.levels[i] != null) this.levels[i].destroyBuffers();
            if (this.scratchLevels[i] != null) this.scratchLevels[i].destroyBuffers();
            this.levels[i] = null;
            this.scratchLevels[i] = null;
        }
    }

    @Override
    public void close() {
        this.closeLevels();
        if (this.emptyTexture != null) this.emptyTexture.destroyBuffers();
        this.uniforms.close();
    }

}
