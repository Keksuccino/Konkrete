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
import de.keksuccino.persephone.media.video.decoder.color.LightMapping;
import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import de.keksuccino.persephone.rendering.texture.TextureReleaser;
import de.keksuccino.persephone.util.CloseableUtils;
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
 * If the GPU can't do the conversion, the pictures come as RGBA pixels already. Then there is only one plane, and it gets copied instead of converted. That only needs what the game itself needs for its own textures. All
 * other texture formats in here are ones that OpenGL 3.3 and Vulkan guarantee, with everything they get used for.<br><br>
 *
 * The RGBA texture has no mipmaps on purpose. They would take another render pass per level for every picture, and a render pass can't read from the texture it writes
 * to, not even from another mip level, so every level would have to get calculated from the full YUV planes again. Five levels take 3.5 times the GPU time and twice the
 * time on the render thread. They also make videos blurry that are only a bit larger than the screen, like most fullscreen backgrounds. Without mipmaps, only very fine lines
 * get lost when a video is tiny in the world.
 */
final class VideoGpuTexture implements TextureHandle {

    private static final int PLANE_USAGE = GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING;
    private static final int TEXTURE_USAGE = GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING;
    /** For {@link #convert}. */
    private static final int CONVERTED_PLANE_USAGE = GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_COPY_SRC;
    /** For {@link #convert}. */
    private static final int CONVERTED_TEXTURE_USAGE = TEXTURE_USAGE | GpuTexture.USAGE_COPY_DST;
    private static final String[] PLANE_SAMPLERS = {"YSampler", "USampler", "VSampler"};
    private static final String VIDEO_INFO_UNIFORM = "VideoInfo";
    /** What {@link VideoShader} needs. */
    static final BindGroupLayout CONVERSION_LAYOUT = BindGroupLayout.builder()
            .withUniform(PLANE_SAMPLERS[0], UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform(PLANE_SAMPLERS[1], UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform(PLANE_SAMPLERS[2], UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform(VIDEO_INFO_UNIFORM, UniformType.UNIFORM_BUFFER)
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
    /** If {@link #videoInfo} doesn't fit to the current picture. */
    private boolean videoInfoOutdated = true;
    /** The colors that the next three fields belong to. */
    @Nullable
    private VideoColors colors;
    @Nullable
    private PixelFormat format;
    /** NULL if the colors don't need one. */
    @Nullable
    private LightMapping mapping;
    @Nullable
    private VideoShader shader;
    /** How many planes the current picture has. */
    private int planeCount;
    /** If the plane has RGBA pixels, so nothing has to get converted. */
    private boolean converted;
    /** If the shader for subtitles doesn't work. */
    private boolean subtitlesBroken;
    /** If the picture is there without subtitles, because nobody called {@link #drawSubtitles(SubtitleTexture, boolean)} for it yet. */
    private boolean clean;
    private boolean hasSubtitles;

    VideoGpuTexture(@NotNull String label) {
        this.label = label;
        this.passLabel = () -> label + " conversion";
    }

    /**
     * Chooses the conversion for a picture. Nearly always, it's the same as for the one before.
     */
    private void setColors(@NotNull VideoColors colors, @NotNull PixelFormat format) {
        if (colors.equals(this.colors) && format.equals(this.format)) return;
        this.colors = colors;
        this.format = format;
        this.mapping = LightMapping.create(colors);
        this.shader = VideoShader.choose(this.mapping, format);
        this.videoInfoOutdated = true;
    }

    /**
     * Shows a new picture. The GPU reads the buffer later, so it has to stay untouched until everything that got recorded so far is finished.
     *
     * @throws RuntimeException If the GPU can't do it, for example because the graphics driver can't compile the shader, or because there is no memory left. Then the texture still has the picture before. If the new one wasn't
     *                          {@link VideoStagingBuffer#isConverted() converted} already, that can still work. Never try the same thing again in every frame, because the game would compile the shader every time.
     */
    void update(@NotNull VideoStagingBuffer picture) {
        try {
            this.show(picture);
        } catch (RuntimeException ex) {
            // They can have a part of the new picture already
            CloseableUtils.closeAfterProblem(this::closePlanes, ex);
            throw ex;
        }
    }

    private void show(@NotNull VideoStagingBuffer picture) {
        this.converted = picture.isConverted();
        this.planeCount = this.converted ? 1 : picture.getFormat().numPlanes();
        if (!this.converted) this.setColors(picture.getColors(), picture.getFormat());
        this.preparePlanes(picture);
        if (!this.converted) this.updateVideoInfo(picture);
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        picture.unmap();
        for (int plane = 0; plane < this.planeCount; plane++) {
            picture.copyPlane(encoder, plane, this.planes[plane]);
        }
        int usage = this.converted ? CONVERTED_TEXTURE_USAGE : TEXTURE_USAGE;
        if (isUsable(this.texture, GpuFormat.RGBA8_UNORM, picture.getWidth(), picture.getHeight()) && (this.texture.usage() == usage)) {
            this.convert(encoder, this.texture, this.textureView);
        } else {
            this.replaceTexture(encoder, usage, picture.getWidth(), picture.getHeight());
        }
        this.clean = true;
        this.hasSubtitles = false;
    }

    /**
     * Creates a new RGBA texture and converts the picture into it. The old one has to stay until all of that worked. Otherwise, the game would draw a closed texture, which would crash it, or one with random pixels.
     */
    private void replaceTexture(@NotNull CommandEncoder encoder, int usage, int width, int height) {
        GpuTexture newTexture = RenderSystem.getDevice().createTexture(this.label, usage, GpuFormat.RGBA8_UNORM, width, height, 1, 1);
        GpuTextureView newView = null;
        try {
            newView = RenderSystem.getDevice().createTextureView(newTexture);
            this.convert(encoder, newTexture, newView);
        } catch (RuntimeException ex) {
            CloseableUtils.closeAfterProblem(newView, ex);
            CloseableUtils.closeAfterProblem(newTexture, ex);
            throw ex;
        }
        GpuTexture oldTexture = this.texture;
        GpuTextureView oldView = this.textureView;
        this.texture = newTexture;
        this.textureView = newView;
        // The GUI of the current frame may have picked up the old texture already and draws it later
        if (oldTexture != null) TextureReleaser.run(() -> closeTexture(oldTexture, oldView));
    }

    /**
     * Turns the planes into the RGBA texture. There are no subtitles in it afterwards.
     */
    private void convert(@NotNull CommandEncoder encoder, @NotNull GpuTexture target, @NotNull GpuTextureView targetView) {
        if (this.converted) {
            encoder.copyTextureToTexture(this.planes[0], target, 0, 0, 0, 0, 0, target.getWidth(0), target.getHeight(0));
            return;
        }
        CompiledRenderPipeline pipeline = this.shader.compile();
        if (pipeline == null) throw new IllegalStateException("The shader for videos doesn't work");
        GpuSampler sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        try (RenderPass renderPass = encoder.createRenderPass(this.passLabel, RenderPassLayouts.COLOR_ONLY, targetView, Optional.empty())) {
            renderPass.setPipeline(pipeline);
            renderPass.setUniform(VIDEO_INFO_UNIFORM, this.videoInfo);
            for (int plane = 0; plane < 3; plane++) {
                // Every sampler needs a texture. The conversion ignores the chroma planes of monochrome video.
                renderPass.setUniform(PLANE_SAMPLERS[plane], this.planeViews[(plane < this.planeCount) ? plane : 0], sampler);
            }
            renderPass.draw(3, 1, 0, 0);
        }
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
        if (this.hasSubtitles && !this.removeSubtitles(encoder)) return;
        if ((view == null) || this.subtitlesBroken) return;
        CompiledRenderPipeline pipeline = RenderSystem.getCompiledPipelineNullable(SUBTITLE_PIPELINE, RenderPassLayouts.COLOR_ONLY.subpass(0));
        if (pipeline == null) {
            // The video still works without them
            this.subtitlesBroken = true;
            return;
        }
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

    /**
     * Converts the current picture again, which is the only way to get rid of its subtitles.
     *
     * @return False if the GPU can't do that anymore. Then the old subtitles have to stay until the next picture, which tells the player about the problem.
     */
    private boolean removeSubtitles(@NotNull CommandEncoder encoder) {
        // There are none after a problem with a picture
        if (this.planes[0] == null) return false;
        try {
            this.convert(encoder, this.texture, this.textureView);
        } catch (RuntimeException ex) {
            // So it doesn't get tried again in every frame
            this.closePlanes();
            return false;
        }
        this.hasSubtitles = false;
        return true;
    }

    private void preparePlanes(@NotNull VideoStagingBuffer picture) {
        GpuFormat planeFormat = this.converted ? GpuFormat.RGBA8_UNORM : ((picture.getFormat().bitDepth() == 8) ? GpuFormat.R8_UNORM : GpuFormat.R16_FLOAT);
        for (int plane = 0; plane < 3; plane++) {
            int width = picture.getPlaneWidth(plane);
            int height = picture.getPlaneHeight(plane);
            boolean needed = plane < this.planeCount;
            if (needed && isUsable(this.planes[plane], planeFormat, width, height)) continue;
            this.closePlane(plane);
            if (!needed) continue;
            // The positions of the chroma pixels depend on the size
            this.videoInfoOutdated = true;
            this.planes[plane] = RenderSystem.getDevice().createTexture(this.label + " " + PLANE_SAMPLERS[plane], this.converted ? CONVERTED_PLANE_USAGE : PLANE_USAGE, planeFormat, width, height, 1, 1);
            if (!this.converted) this.planeViews[plane] = RenderSystem.getDevice().createTextureView(this.planes[plane]);
        }
    }

    private static boolean isUsable(@Nullable GpuTexture texture, @NotNull GpuFormat format, int width, int height) {
        return (texture != null) && (texture.getFormat() == format) && (texture.getWidth(0) == width) && (texture.getHeight(0) == height);
    }

    /**
     * The numbers of the conversion only change together with the colors or the size of the picture.
     */
    private void updateVideoInfo(@NotNull VideoStagingBuffer picture) {
        if (!this.videoInfoOutdated) return;
        float[] info = VideoColorConversion.create(this.colors, this.mapping, this.format, picture.getWidth(), picture.getHeight());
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
        this.videoInfoOutdated = false;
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
        this.closePlanes();
        closeTexture(this.texture, this.textureView);
        this.texture = null;
        this.textureView = null;
        if (this.videoInfo != null) this.videoInfo.close();
        this.videoInfo = null;
        this.videoInfoOutdated = true;
    }

    private void closePlanes() {
        for (int plane = 0; plane < 3; plane++) this.closePlane(plane);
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
