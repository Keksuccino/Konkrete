package de.keksuccino.persephone.rendering.shape;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;

/**
 * All shapes without a texture use the same pipeline, no matter how they look, so Minecraft can draw many of them at once.
 */
final class ShapePipelines {

    static final VertexFormat PLAIN_FORMAT = createFormat(false);
    static final VertexFormat TEXTURED_FORMAT = createFormat(true);
    static final GuiPipeline PLAIN = createPipeline(false);
    static final GuiPipeline TEXTURED = createPipeline(true);

    private ShapePipelines() {
    }

    // The names and types have to match shape.vsh, and ShapeRenderState writes the vertices in exactly this order
    @NotNull
    private static VertexFormat createFormat(boolean textured) {
        VertexFormat.Builder builder = VertexFormat.builder(0);
        builder.addAttribute(DefaultVertexFormat.POSITION_SEMANTIC_NAME, GpuFormat.RGB32_FLOAT);
        builder.addAttribute("ShapePosition", GpuFormat.RG32_FLOAT);
        builder.addAttribute("ShapeInfo", GpuFormat.RGBA32_FLOAT);
        builder.addAttribute("ShapeDetails", GpuFormat.RGBA32_FLOAT);
        builder.addAttribute("ShadowInfo", GpuFormat.RGBA32_FLOAT);
        builder.addAttribute("FillTopLeft", GpuFormat.RGBA8_UNORM);
        builder.addAttribute("FillTopRight", GpuFormat.RGBA8_UNORM);
        builder.addAttribute("FillBottomRight", GpuFormat.RGBA8_UNORM);
        builder.addAttribute("FillBottomLeft", GpuFormat.RGBA8_UNORM);
        builder.addAttribute("OutlineColor", GpuFormat.RGBA8_UNORM);
        builder.addAttribute("ShadowColor", GpuFormat.RGBA8_UNORM);
        if (textured) builder.addAttribute("TextureRegion", GpuFormat.RGBA32_FLOAT);
        return builder.build();
    }

    @NotNull
    private static GuiPipeline createPipeline(boolean textured) {
        return GuiPipeline.of(() -> {
            Identifier shader = Identifier.fromNamespaceAndPath("persephone", "core/shape");
            RenderPipeline.Builder builder = RenderPipeline.builder();
            builder.withLocation(Identifier.fromNamespaceAndPath("persephone", textured ? "pipeline/shape_textured" : "pipeline/shape"));
            builder.withVertexShader(shader);
            builder.withFragmentShader(shader);
            builder.withBindGroupLayout(BindGroupLayouts.GLOBALS);
            builder.withBindGroupLayout(BindGroupLayouts.PROJECTION);
            builder.withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS);
            if (textured) {
                builder.withBindGroupLayout(BindGroupLayouts.SAMPLER0);
                builder.withShaderDefine("TEXTURED");
            }
            // The shader outputs premultiplied colors, because the fill, the outline and the shadow get mixed in there
            builder.withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA));
            builder.withVertexBinding(0, textured ? TEXTURED_FORMAT : PLAIN_FORMAT);
            builder.withPrimitiveTopology(PrimitiveTopology.QUADS);
            // Shapes would disappear in mirrored poses otherwise
            builder.withCull(false);
            return builder.build();
        });
    }

}
