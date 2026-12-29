package de.keksuccino.persephone.media.video.player;

import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import de.keksuccino.persephone.Persephone;
import de.keksuccino.persephone.media.video.decoder.VideoColors;
import de.keksuccino.persephone.rendering.texture.TextureReleaser;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.texture.TextureHandle;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.system.MemoryStack;
import java.nio.ByteBuffer;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * The GPU side of a {@link VideoTexture}: three textures with the YUV planes of the picture, and the RGBA texture that the game sees. A render pass converts
 * every new picture once, because everything in the game that draws a texture expects RGBA pixels. Subtitles can get drawn above the picture, see {@link #drawSubtitles(SubtitleTexture, boolean)}. Must only
 * be used on the render thread.<br><br>
 *
 * The RGBA texture has no mipmaps on purpose. They would take another render pass per level for every picture, and a render pass can't read from the texture it writes
 * to, not even from another mip level, so every level would have to get calculated from the full YUV planes again. Five levels take 3.5 times the GPU time and twice the
 * time on the render thread. They also make videos blurry that are only a bit larger than the screen, like most fullscreen backgrounds. Without mipmaps, only very fine lines
 * get lost when a video is tiny in the world.
 */
final class VideoGpuTexture implements TextureHandle {

    private static final int PLANE_USAGE = GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING;
    private static final int TEXTURE_USAGE = GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING;
    private static final String[] PLANE_SAMPLERS = {"YSampler", "USampler", "VSampler"};
    private static final String VIDEO_INFO_UNIFORM = "VideoInfo";
    private static final BindGroupLayout BIND_GROUP_LAYOUT = BindGroupLayout.builder()
            .withUniform(PLANE_SAMPLERS[0], UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform(PLANE_SAMPLERS[1], UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform(PLANE_SAMPLERS[2], UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform(VIDEO_INFO_UNIFORM, UniformType.UNIFORM_BUFFER)
            .build();
    // Draws one triangle that covers the whole texture and replaces its pixels
    private static final RenderPipeline PIPELINE = RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath(Persephone.MOD_ID, "pipeline/video"))
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withVertexShader("core/screentriangle")
            .withFragmentShader(Identifier.fromNamespaceAndPath(Persephone.MOD_ID, "core/video"))
            .withColorTargetState(new ColorTargetState(Optional.empty(), ColorTargetState.WRITE_ALL))
            .withBindGroupLayout(BIND_GROUP_LAYOUT)
            .build();

    private static final String SUBTITLE_SAMPLER = "SubtitleSampler";
    private static final RenderPipeline SUBTITLE_PIPELINE = RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath(Persephone.MOD_ID, "pipeline/video_subtitles"))
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withVertexShader("core/screentriangle")
            .withFragmentShader(Identifier.fromNamespaceAndPath(Persephone.MOD_ID, "core/video_subtitles"))
            .withColorTargetState(new ColorTargetState(Optional.of(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA), ColorTargetState.WRITE_ALL))
            .withBindGroupLayout(BindGroupLayout.builder().withUniform(SUBTITLE_SAMPLER, UniformType.COMBINED_IMAGE_SAMPLER).build())
            .build();

    @NotNull
    private final String label;
    @NotNull
    private final Supplier<String> passLabel;
    private final GpuTexture[] planes = new GpuTexture[3];
    private final GpuTextureView[] planeViews = new GpuTextureView[3];
    /** The RGBA texture, NULL as long as there is no picture. */
    @Nullable
    private GpuTexture texture;
    @Nullable
    private GpuTextureView textureView;
    @Nullable
    private GpuBuffer videoInfo;
    /** The colors that {@link #videoInfo} got calculated from. */
    @Nullable
    private VideoColors videoInfoColors;
    /** How many planes the current picture has. */
    private int planeCount;
    /** If the picture is there without subtitles, because nobody called {@link #drawSubtitles(SubtitleTexture, boolean)} for it yet. */
    private boolean clean;
    private boolean hasSubtitles;

    VideoGpuTexture(@NotNull String label) {
        this.label = label;
        this.passLabel = () -> label + " conversion";
    }

    /**
     * Shows a new picture. The GPU reads the buffer later, so it has to stay untouched until everything that got recorded so far is finished.
     */
    void update(@NotNull VideoStagingBuffer picture) {
        // Comes first, because it fails if the shader is broken. The first call after every resource reload compiles it
        CompiledRenderPipeline pipeline = RenderSystem.getCompiledPipeline(PIPELINE, RenderPassLayouts.COLOR_ONLY.subpass(0));
        this.planeCount = picture.getColors().monochrome() ? 1 : 3;
        this.prepareTextures(picture, this.planeCount);
        this.updateVideoInfo(picture);
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        picture.unmap();
        for (int plane = 0; plane < this.planeCount; plane++) {
            picture.copyPlane(encoder, plane, this.planes[plane]);
        }
        this.convert(encoder, pipeline);
    }

    private void convert(@NotNull CommandEncoder encoder, @NotNull CompiledRenderPipeline pipeline) {
        GpuSampler sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        try (RenderPass renderPass = encoder.createRenderPass(this.passLabel, RenderPassLayouts.COLOR_ONLY, this.textureView, Optional.empty())) {
            renderPass.setPipeline(pipeline);
            renderPass.setUniform(VIDEO_INFO_UNIFORM, this.videoInfo);
            for (int plane = 0; plane < 3; plane++) {
                // Every sampler needs a texture. The conversion ignores the chroma planes of monochrome video.
                renderPass.setUniform(PLANE_SAMPLERS[plane], this.planeViews[(plane < this.planeCount) ? plane : 0], sampler);
            }
            renderPass.draw(3, 1, 0, 0);
        }
        this.clean = true;
        this.hasSubtitles = false;
    }

    /**
     * Draws subtitles above the current picture. If there are other ones already, the picture gets converted again. Does nothing if everything is up to date.
     *
     * @param subtitles NULL for none.
     * @param changed If the subtitles look different than in the last call.
     */
    void drawSubtitles(@Nullable SubtitleTexture subtitles, boolean changed) {
        GpuTextureView view = (subtitles != null) ? subtitles.getTextureView() : null;
        if ((this.textureView == null) || (!this.clean && !changed && ((view != null) == this.hasSubtitles))) return;
        this.clean = false;
        if ((view == null) && !this.hasSubtitles) return;
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        if (this.hasSubtitles) this.convert(encoder, RenderSystem.getCompiledPipeline(PIPELINE, RenderPassLayouts.COLOR_ONLY.subpass(0)));
        this.clean = false;
        if (view == null) return;
        CompiledRenderPipeline pipeline = RenderSystem.getCompiledPipeline(SUBTITLE_PIPELINE, RenderPassLayouts.COLOR_ONLY.subpass(0));
        float scaleX = this.textureView.getWidth(0) / (float) view.getWidth(0);
        float scaleY = this.textureView.getHeight(0) / (float) view.getHeight(0);
        try (RenderPass renderPass = encoder.createRenderPass(this.passLabel, RenderPassLayouts.COLOR_ONLY, this.textureView, Optional.empty())) {
            renderPass.setPipeline(pipeline);
            renderPass.setUniform(SUBTITLE_SAMPLER, view, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            for (SubtitleUpdate.Region image : subtitles.getImages()) {
                int left = (int) Math.floor(image.x() * scaleX);
                int top = (int) Math.floor(image.y() * scaleY);
                int right = Math.min(this.textureView.getWidth(0), (int) Math.ceil((image.x() + image.width()) * scaleX));
                int bottom = Math.min(this.textureView.getHeight(0), (int) Math.ceil((image.y() + image.height()) * scaleY));
                renderPass.enableScissor(left, top, right - left, bottom - top);
                renderPass.draw(3, 1, 0, 0);
            }
        }
        this.hasSubtitles = true;
    }

    private void prepareTextures(@NotNull VideoStagingBuffer picture, int planeCount) {
        for (int plane = 0; plane < 3; plane++) {
            int width = picture.getPlaneWidth(plane);
            int height = picture.getPlaneHeight(plane);
            boolean needed = plane < planeCount;
            if (needed && hasSize(this.planes[plane], width, height)) continue;
            this.closePlane(plane);
            if (!needed) continue;
            this.planes[plane] = RenderSystem.getDevice().createTexture(this.label + " " + PLANE_SAMPLERS[plane], PLANE_USAGE, GpuFormat.R8_UNORM, width, height, 1, 1);
            this.planeViews[plane] = RenderSystem.getDevice().createTextureView(this.planes[plane]);
        }
        if (!hasSize(this.texture, picture.getWidth(), picture.getHeight())) {
            GpuTexture oldTexture = this.texture;
            GpuTextureView oldView = this.textureView;
            // The old texture has to stay until the new one exists. If that fails, the game still draws the old one, and drawing a closed texture would crash it
            GpuTexture newTexture = RenderSystem.getDevice().createTexture(this.label, TEXTURE_USAGE, GpuFormat.RGBA8_UNORM, picture.getWidth(), picture.getHeight(), 1, 1);
            this.textureView = RenderSystem.getDevice().createTextureView(newTexture);
            this.texture = newTexture;
            this.videoInfoColors = null;
            // The GUI of the current frame may have picked up the old texture already and draws it later
            if (oldTexture != null) TextureReleaser.run(() -> closeTexture(oldTexture, oldView));
        }
    }

    private static boolean hasSize(@Nullable GpuTexture texture, int width, int height) {
        return (texture != null) && (texture.getWidth(0) == width) && (texture.getHeight(0) == height);
    }

    /**
     * The numbers of the conversion only change together with the colors or the size of the picture.
     */
    private void updateVideoInfo(@NotNull VideoStagingBuffer picture) {
        if (picture.getColors().equals(this.videoInfoColors)) return;
        this.videoInfoColors = picture.getColors();
        float[] info = VideoColorConversion.create(picture.getColors(), picture.getWidth(), picture.getHeight());
        try (MemoryStack stack = MemoryStack.stackPush()) {
            Std140Builder builder = Std140Builder.onStack(stack, VideoColorConversion.FLOATS * Float.BYTES);
            for (int i = 0; i < info.length; i += 4) {
                builder.putVec4(info[i], info[i + 1], info[i + 2], info[i + 3]);
            }
            ByteBuffer data = builder.get();
            if (this.videoInfo == null) {
                this.videoInfo = RenderSystem.getDevice().createBuffer(() -> this.label + " info", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, data);
            } else {
                RenderSystem.getDevice().createCommandEncoder().writeToBuffer(this.videoInfo.slice(), data);
            }
        }
    }

    /**
     * Only allowed after the first {@link #update(VideoStagingBuffer)}, because there is no texture before that.
     */
    @Override
    @NotNull
    public GpuTextureView textureView() {
        if (this.textureView == null) throw new IllegalStateException("The video has no picture");
        return this.textureView;
    }

    @Override
    @NotNull
    public GpuSampler sampler() {
        return RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
    }

    /**
     * Frees everything. Nothing of the current frame may still draw the texture. Closing it again does nothing.
     */
    void close() {
        for (int plane = 0; plane < 3; plane++) {
            this.closePlane(plane);
        }
        closeTexture(this.texture, this.textureView);
        this.texture = null;
        this.textureView = null;
        if (this.videoInfo != null) this.videoInfo.close();
        this.videoInfo = null;
        this.videoInfoColors = null;
    }

    private void closePlane(int plane) {
        closeTexture(this.planes[plane], this.planeViews[plane]);
        this.planes[plane] = null;
        this.planeViews[plane] = null;
    }

    private static void closeTexture(@Nullable GpuTexture texture, @Nullable GpuTextureView view) {
        if (view != null) view.close();
        if (texture != null) texture.close();
    }

}
