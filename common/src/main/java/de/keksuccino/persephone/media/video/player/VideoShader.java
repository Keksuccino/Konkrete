package de.keksuccino.persephone.media.video.player;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import de.keksuccino.persephone.Persephone;
import de.keksuccino.persephone.media.video.decoder.color.LightMapping;
import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Locale;
import java.util.Optional;

/**
 * The versions of the shader {@code video.fsh}. Every video uses the cheapest one that is right for its colors. A version only gets compiled when a video needs it.
 */
enum VideoShader {

    /** 8 bits, and the colors of normal screens. That's nearly every video. */
    PLAIN,
    /** More than 8 bits, but also the colors of normal screens. */
    DITHERED("DITHERED"),
    /** Videos without HDR, but with the colors of BT.2020 or P3. */
    WIDE_GAMUT("DITHERED", "LIGHT_GAMMA"),
    CONSTANT_LUMINANCE("DITHERED", "LIGHT_GAMMA", "CONSTANT_LUMINANCE"),
    PQ("DITHERED", "LIGHT_PQ"),
    HLG("DITHERED", "LIGHT_HLG");

    private final String[] defines;
    /** NULL until the first video needs it. */
    @Nullable
    private RenderPipeline pipeline;

    /**
     * @param defines See the start of the shader.
     */
    VideoShader(@NotNull String @NotNull ... defines) {
        this.defines = defines;
    }

    private RenderPipeline createPipeline() {
        // Draws one triangle that covers the whole texture and replaces its pixels
        RenderPipeline.Builder builder = RenderPipeline.builder()
                .withLocation(Identifier.fromNamespaceAndPath(Persephone.MOD_ID, "pipeline/video_" + this.name().toLowerCase(Locale.ROOT)))
                .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                .withVertexShader("core/screentriangle")
                .withFragmentShader(Identifier.fromNamespaceAndPath(Persephone.MOD_ID, "core/video"))
                .withColorTargetState(new ColorTargetState(Optional.empty(), ColorTargetState.WRITE_ALL))
                .withBindGroupLayout(VideoGpuTexture.CONVERSION_LAYOUT);
        for (String define : this.defines) builder.withShaderDefine(define);
        return builder.build();
    }

    /**
     * @param mapping NULL if the video doesn't need one.
     */
    @NotNull
    static VideoShader choose(@Nullable LightMapping mapping, @NotNull PixelFormat format) {
        if (mapping == null) return (format.bitDepth() > 8) ? DITHERED : PLAIN;
        return switch (mapping.transfer) {
            case GAMMA -> mapping.constantLuminance ? CONSTANT_LUMINANCE : WIDE_GAMUT;
            case PQ -> PQ;
            case HLG -> HLG;
        };
    }

    /**
     * Only on the render thread. The first call after every resource reload compiles the shader.
     *
     * @return NULL if that fails. The game already wrote the reason into the log then.
     */
    @Nullable
    CompiledRenderPipeline compile() {
        if (this.pipeline == null) this.pipeline = this.createPipeline();
        return RenderSystem.getCompiledPipelineNullable(this.pipeline, RenderPassLayouts.COLOR_ONLY.subpass(0));
    }

}
