package de.keksuccino.persephone.rendering.glsl;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * One pass of a single shader, with everything it owns on the GPU.
 */
final class GlslPassState implements AutoCloseable {

    private static final int VERTEX_COUNT = 6;

    private final GlslPass pass;
    private final String debugName;
    /** NULL for the image, which renders directly to the screen. */
    @Nullable
    private final GlslPingPongTarget target;
    private final GlslTexture[] channels = new GlslTexture[GlslCode.CHANNEL_COUNT];
    @Nullable
    private GlslCode code;
    @Nullable
    private GlslProgram.Key key;
    @Nullable
    private GlslProgram program;
    private List<GlslError> errors = List.of();
    @Nullable
    private GpuBuffer uniformBuffer;
    @Nullable
    private ByteBuffer uniformData;
    private int frame;

    GlslPassState(@NotNull GlslPass pass) {
        this.pass = pass;
        this.debugName = "GLSL shader " + pass.getDisplayName();
        this.target = pass.isBuffer() ? new GlslPingPongTarget(this.debugName) : null;
    }

    @NotNull
    GlslPass getPass() {
        return this.pass;
    }

    /**
     * Has to get called in every frame, before everything else. Compiles the code if that didn't happen yet.
     *
     * @param code Has to contain this pass.
     */
    void setCode(@NotNull GlslCode code, @NotNull GlslTarget target, @NotNull GpuFormat format) {
        if ((this.key == null) || (this.code != code) || !this.key.target().equals(target) || (this.key.format() != format)) {
            // New code means that the last image and the number of the frame belong to a different shader. How the pixels get blended has nothing to do with that.
            if (!code.hasSamePass(this.code, this.pass)) this.restart();
            this.code = code;
            this.key = new GlslProgram.Key(Objects.requireNonNull(code.getSource(this.pass)), code.getMode(), code.getEnvironment(), target, format);
            this.program = null;
        }
        if ((this.program == null) || this.program.isClosed()) {
            this.program = GlslPrograms.get(this.key);
            this.errors = this.program.getProblems().stream().map(problem -> new GlslError(this.pass, problem.line(), problem.message())).toList();
        }
        this.program.markUsed();
    }

    private void restart() {
        this.frame = 0;
        if (this.target != null) this.target.close();
    }

    /**
     * Makes the image of a buffer as big as the area.
     */
    void resize(int width, int height) {
        if ((this.target != null) && this.target.resize(width, height)) this.frame = 0;
    }

    /**
     * The errors in the code. Nothing else of this pass works if there are any.
     */
    @NotNull
    List<GlslError> getErrors() {
        return this.errors;
    }

    @NotNull
    GlslInterface getInterface() {
        return Objects.requireNonNull(Objects.requireNonNull(this.program).getInterface());
    }

    @NotNull
    GlslPingPongTarget getTarget() {
        return Objects.requireNonNull(this.target);
    }

    /**
     * What {@code iChannel0} to {@code iChannel3} show in the current frame. This is the array of the pass itself and not a copy, because {@link GlslRenderer} has to fill it in every frame, before
     * the uniforms get written and the pass renders. Until then, it contains NULL or the textures of the last frame.
     */
    @Nullable
    GlslTexture @NotNull [] getChannels() {
        return this.channels;
    }

    /**
     * How many frames this pass already rendered.
     */
    int getFrame() {
        return this.frame;
    }

    /**
     * Returns the memory for the uniforms, which only contains zeros.
     */
    @NotNull
    ByteBuffer startUniforms() {
        int size = this.getInterface().size();
        if ((this.uniformData == null) || (this.uniformData.capacity() != size)) {
            MemoryUtil.memFree(this.uniformData);
            this.uniformData = MemoryUtil.memAlloc(size);
        }
        MemoryUtil.memSet(this.uniformData, 0);
        return this.uniformData;
    }

    /**
     * Copies the uniforms to the GPU. Minecraft doesn't need the memory anymore after that, so the next frame can use it again.
     */
    void uploadUniforms() {
        ByteBuffer data = Objects.requireNonNull(this.uniformData);
        if ((this.uniformBuffer != null) && (this.uniformBuffer.size() == data.capacity())) {
            RenderSystem.getDevice().createCommandEncoder().writeToBuffer(this.uniformBuffer.slice(), data);
            return;
        }
        if (this.uniformBuffer != null) this.uniformBuffer.close();
        this.uniformBuffer = null;
        this.uniformBuffer = RenderSystem.getDevice().createBuffer(() -> this.debugName + " uniforms", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, data);
    }

    void render(@NotNull CommandEncoder encoder, @NotNull GpuTextureView output, @NotNull GlslTextures textures) {
        GlslProgram program = Objects.requireNonNull(this.program);
        GlslInterface shaderInterface = this.getInterface();
        try (RenderPass renderPass = encoder.createRenderPass(() -> this.debugName, program.getRenderPassLayout(), output, Optional.empty())) {
            renderPass.setPipeline(Objects.requireNonNull(program.getPipeline()));
            renderPass.setUniform(shaderInterface.blockName(), Objects.requireNonNull(this.uniformBuffer));
            for (String sampler : shaderInterface.samplers()) {
                GlslTexture texture = textures.getSampler(sampler, this.channels);
                renderPass.setUniform(sampler, texture.view(), texture.sampler());
            }
            renderPass.draw(VERTEX_COUNT, 1, 0, 0);
        }
    }

    /**
     * Has to get called after all passes rendered, because they still need the images of this frame and the last one before.
     */
    void finishFrame() {
        if (this.frame < Integer.MAX_VALUE) this.frame++;
        if (this.target != null) this.target.swap();
    }

    /**
     * Frees everything. The pass can get used again, but starts from the beginning.
     */
    @Override
    public void close() {
        this.restart();
        this.code = null;
        this.key = null;
        this.program = null;
        Arrays.fill(this.channels, null);
        if (this.uniformBuffer != null) this.uniformBuffer.close();
        this.uniformBuffer = null;
        MemoryUtil.memFree(this.uniformData);
        this.uniformData = null;
    }

}
