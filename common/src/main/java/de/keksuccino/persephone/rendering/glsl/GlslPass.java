package de.keksuccino.persephone.rendering.glsl;

import org.jetbrains.annotations.NotNull;

/**
 * The parts of a shader, in the order they get rendered in.
 *
 * <p>{@link #IMAGE} is what shows up on the screen, and every shader needs it. The buffers are optional and render into textures that all passes can use, see {@link GlslInput}.</p>
 */
public enum GlslPass {

    BUFFER_A("Buffer A"),
    BUFFER_B("Buffer B"),
    BUFFER_C("Buffer C"),
    BUFFER_D("Buffer D"),
    IMAGE("Image");

    static final int COUNT = values().length;

    private final String displayName;

    GlslPass(@NotNull String displayName) {
        this.displayName = displayName;
    }

    /**
     * The name this pass has on Shadertoy, which is the same in every language.
     */
    @NotNull
    public String getDisplayName() {
        return this.displayName;
    }

    public boolean isBuffer() {
        return this != IMAGE;
    }

    boolean rendersBefore(@NotNull GlslPass other) {
        return this.compareTo(other) < 0;
    }

}
