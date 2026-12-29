package de.keksuccino.persephone.rendering.glsl;

import com.mojang.blaze3d.systems.RenderSystem;
import de.keksuccino.persephone.rendering.RenderUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * The code of a {@link GlslShader} and how its passes belong together. Never changes, so it can get shared by multiple shaders.
 *
 * <pre>{@code
 * // Buffer A remembers its last image, and the image shows it
 * GlslCode code = GlslCode.builder()
 *         .pass(GlslPass.BUFFER_A, bufferCode, GlslInput.BUFFER_A, GlslInput.TEXTURE_0)
 *         .pass(GlslPass.IMAGE, imageCode, GlslInput.BUFFER_A)
 *         .build();
 * }</pre>
 *
 * <p>See {@link GlslMode} for the functions the code needs, and {@link GlslEnvironment} for everything it can use.</p>
 */
public final class GlslCode {

    static final int CHANNEL_COUNT = GlslInterface.CHANNELS.size();

    private static final GlslInput[] DEFAULT_INPUTS = {GlslInput.TEXTURE_0, GlslInput.TEXTURE_1, GlslInput.TEXTURE_2, GlslInput.TEXTURE_3};

    private final String[] sources;
    private final GlslInput[][] inputs;
    private final GlslMode mode;
    private final GlslEnvironment environment;
    private final boolean blending;

    private GlslCode(@NotNull Builder builder) {
        this.sources = builder.sources.clone();
        this.inputs = builder.inputs.clone();
        this.mode = builder.mode;
        this.environment = builder.environment;
        this.blending = builder.blending;
    }

    /**
     * Creates the code of a normal shader, which is a single piece of code with a {@code mainImage}, like on Shadertoy, or with a {@code main}. Use {@link #builder()} for shaders with buffers, other
     * inputs or an own {@link GlslEnvironment}.
     *
     * <p>{@code iChannel0} to {@code iChannel3} show the textures from {@link GlslShader#setTexture(int, de.keksuccino.persephone.rendering.texture.RenderableTexture)}. Blank code is allowed and
     * renders nothing.</p>
     */
    @NotNull
    public static GlslCode of(@NotNull String imageSource) {
        return builder().pass(GlslPass.IMAGE, imageSource).build();
    }

    @NotNull
    public static Builder builder() {
        return new Builder();
    }

    /**
     * True if there is no code for the image, so the shader renders nothing.
     */
    public boolean isEmpty() {
        return !this.hasPass(GlslPass.IMAGE);
    }

    public boolean hasPass(@NotNull GlslPass pass) {
        return this.sources[pass.ordinal()] != null;
    }

    /**
     * Returns NULL if the shader doesn't have this pass.
     */
    @Nullable
    public String getSource(@NotNull GlslPass pass) {
        return this.sources[pass.ordinal()];
    }

    /**
     * @param channel From 0 to 3.
     */
    @NotNull
    public GlslInput getInput(@NotNull GlslPass pass, int channel) {
        return this.inputs[pass.ordinal()][channel];
    }

    @NotNull
    public GlslMode getMode() {
        return this.mode;
    }

    @NotNull
    public GlslEnvironment getEnvironment() {
        return this.environment;
    }

    public boolean hasBlending() {
        return this.blending;
    }

    /**
     * Compiles all passes, but doesn't create anything on the GPU, for example to show errors while the user still writes the shader. Takes a few milliseconds and works in every thread.
     *
     * @return All errors, or an empty list if the code is fine or if there is no code. In very rare cases, the driver of the GPU can still reject a shader without errors.
     */
    @NotNull
    public List<GlslError> check() {
        boolean vulkan = (RenderSystem.tryGetDevice() != null) && RenderUtils.isVulkanActive();
        List<GlslError> errors = new ArrayList<>();
        for (GlslPass pass : GlslPass.values()) {
            String source = this.getSource(pass);
            if (source == null) continue;
            GlslTarget target = new GlslTarget(vulkan, !pass.isBuffer(), this.blending, false);
            for (GlslProblem problem : GlslSelection.select(source, this.mode, this.environment, target, GlslSelection::check).problems()) {
                errors.add(new GlslError(pass, problem.line(), problem.message()));
            }
        }
        return List.copyOf(errors);
    }

    /**
     * True if the given code does the same in this pass, so the pass can keep its last image and the number of its frames.
     */
    boolean hasSamePass(@Nullable GlslCode other, @NotNull GlslPass pass) {
        if (this == other) return true;
        int index = pass.ordinal();
        return (other != null) && Objects.equals(this.sources[index], other.sources[index]) && Arrays.equals(this.inputs[index], other.inputs[index]) && (this.mode == other.mode) && this.environment.equals(other.environment);
    }

    @Override
    public boolean equals(@Nullable Object other) {
        if (this == other) return true;
        if (!(other instanceof GlslCode code)) return false;
        return Arrays.equals(this.sources, code.sources) && Arrays.deepEquals(this.inputs, code.inputs) && (this.mode == code.mode) && this.environment.equals(code.environment) && (this.blending == code.blending);
    }

    @Override
    public int hashCode() {
        return (31 * Arrays.hashCode(this.sources)) + Arrays.deepHashCode(this.inputs);
    }

    public static final class Builder {

        private final String[] sources = new String[GlslPass.COUNT];
        private final GlslInput[][] inputs = new GlslInput[GlslPass.COUNT][];
        private GlslMode mode = GlslMode.AUTO;
        private GlslEnvironment environment = GlslEnvironment.DEFAULT;
        private boolean blending = true;

        private Builder() {
            Arrays.fill(this.inputs, DEFAULT_INPUTS);
        }

        /**
         * Sets the code of a pass and what it sees in its samplers.
         *
         * @param source NULL or blank code removes the pass.
         * @param inputs What {@code iChannel0} to {@code iChannel3} show. Without any inputs, they show the textures 0 to 3. With less than 4 inputs, the other channels stay empty.
         */
        @NotNull
        public Builder pass(@NotNull GlslPass pass, @Nullable String source, @NotNull GlslInput... inputs) {
            if (inputs.length > CHANNEL_COUNT) throw new IllegalArgumentException("A pass only has " + CHANNEL_COUNT + " inputs, but got " + inputs.length);
            this.sources[pass.ordinal()] = ((source != null) && !source.isBlank()) ? source : null;
            GlslInput[] channels = DEFAULT_INPUTS;
            if (inputs.length > 0) {
                channels = Arrays.copyOf(inputs, CHANNEL_COUNT);
                Arrays.fill(channels, inputs.length, CHANNEL_COUNT, GlslInput.NONE);
            }
            this.inputs[pass.ordinal()] = channels;
            return this;
        }

        /**
         * Which function of the code draws the pixels. {@link GlslMode#AUTO} by default.
         */
        @NotNull
        public Builder mode(@NotNull GlslMode mode) {
            this.mode = Objects.requireNonNull(mode);
            return this;
        }

        /**
         * Which uniforms the code can use without declaring them. {@link GlslEnvironment#DEFAULT} by default.
         */
        @NotNull
        public Builder environment(@NotNull GlslEnvironment environment) {
            this.environment = Objects.requireNonNull(environment);
            return this;
        }

        /**
         * If the transparent pixels of the image show what is behind the shader. Without blending, everything in the area gets replaced and the alpha has no meaning. Active by default.
         */
        @NotNull
        public Builder blending(boolean blending) {
            this.blending = blending;
            return this;
        }

        @NotNull
        public GlslCode build() {
            return new GlslCode(this);
        }

    }

}
