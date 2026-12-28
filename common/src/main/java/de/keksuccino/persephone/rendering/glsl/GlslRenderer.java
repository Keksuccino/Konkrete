package de.keksuccino.persephone.rendering.glsl;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import org.jetbrains.annotations.NotNull;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * Renders the passes of a single shader and owns everything it needs on the GPU.
 */
final class GlslRenderer implements AutoCloseable {

    private final GlslPassState[] passes = new GlslPassState[GlslPass.COUNT];
    /** The passes the current code has, in the order they get rendered in. */
    private final List<GlslPassState> activePasses = new ArrayList<>(GlslPass.COUNT);

    GlslRenderer() {
        for (GlslPass pass : GlslPass.values()) {
            this.passes[pass.ordinal()] = new GlslPassState(pass);
        }
    }

    /**
     * Has to get called in every frame. Compiles everything that didn't get compiled yet and frees passes that the code doesn't have anymore.
     *
     * @return The errors in the code. It can only get rendered if there are none.
     */
    @NotNull
    List<GlslError> prepare(@NotNull GlslCode code, boolean vulkan, boolean cornerRadii, @NotNull GpuTextureView output) {
        this.activePasses.clear();
        List<GlslError> errors = List.of();
        for (GlslPassState state : this.passes) {
            GlslPass pass = state.getPass();
            if (!code.hasPass(pass)) {
                state.close();
                continue;
            }
            if (pass.isBuffer()) {
                state.setCode(code, new GlslTarget(vulkan, false, false, false), GlslPingPongTarget.FORMAT);
            } else {
                state.setCode(code, new GlslTarget(vulkan, true, code.hasBlending(), cornerRadii), output.texture().getFormat());
            }
            this.activePasses.add(state);
            if (state.getErrors().isEmpty()) continue;
            if (errors.isEmpty()) {
                errors = state.getErrors();
            } else {
                errors = Stream.concat(errors.stream(), state.getErrors().stream()).toList();
            }
        }
        return errors;
    }

    void render(@NotNull GlslCode code, @NotNull GlslFrame frame, @NotNull GlslTextures textures, @NotNull GlslUniformValues uniforms, @NotNull GpuTextureView output) {
        for (GlslPassState state : this.activePasses) {
            state.resize(frame.area().width(), frame.area().height());
        }
        // Everything has to be on the GPU before the first pass starts, because nothing can get uploaded while a pass renders
        for (GlslPassState state : this.activePasses) {
            this.connectChannels(code, state, textures);
            GlslInterface shaderInterface = state.getInterface();
            ByteBuffer data = state.startUniforms();
            frame.write(data, state);
            uniforms.write(shaderInterface.uniforms(), data);
            if (!state.getPass().isBuffer() && !frame.cornerRadii().isNone()) frame.writeCornerRadii(data, shaderInterface.getCornerRadiiOffset());
            state.uploadUniforms();
        }
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        for (GlslPassState state : this.activePasses) {
            state.render(encoder, state.getPass().isBuffer() ? state.getTarget().getNewImage() : output, textures);
        }
        for (GlslPassState state : this.activePasses) {
            state.finishFrame();
        }
    }

    private void connectChannels(@NotNull GlslCode code, @NotNull GlslPassState state, @NotNull GlslTextures textures) {
        GlslTexture[] channels = state.getChannels();
        for (int i = 0; i < channels.length; i++) {
            GlslInput input = code.getInput(state.getPass(), i);
            GlslPass buffer = input.getBuffer();
            if ((buffer != null) && code.hasPass(buffer)) {
                // Buffers that come earlier already rendered their new image when this pass starts
                channels[i] = GlslTexture.ofBuffer(this.passes[buffer.ordinal()].getTarget(), buffer.rendersBefore(state.getPass()));
            } else {
                channels[i] = (input.getTextureSlot() >= 0) ? textures.getSlot(input.getTextureSlot()) : textures.getMissing();
            }
        }
    }

    /**
     * How many frames the image already rendered.
     */
    int getFrameCount() {
        return this.passes[GlslPass.IMAGE.ordinal()].getFrame();
    }

    /**
     * Frees everything. Rendering again starts from the beginning.
     */
    @Override
    public void close() {
        this.activePasses.clear();
        for (GlslPassState state : this.passes) {
            state.close();
        }
    }

}
