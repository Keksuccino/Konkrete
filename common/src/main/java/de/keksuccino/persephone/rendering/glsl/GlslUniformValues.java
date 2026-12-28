package de.keksuccino.persephone.rendering.glsl;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The values that a mod gave to the uniforms of a shader.
 */
final class GlslUniformValues {

    /** The values are float or int arrays. */
    private final Map<String, Object> values = new HashMap<>();
    @Nullable
    private GlslUniformSource source;

    void set(@NotNull String name, float @NotNull [] values) {
        // Many uniforms change in every frame, so this only creates a new array if it has to
        if ((this.values.get(name) instanceof float[] existing) && (existing.length == values.length)) {
            System.arraycopy(values, 0, existing, 0, values.length);
        } else {
            this.values.put(name, values.clone());
        }
    }

    void set(@NotNull String name, int @NotNull [] values) {
        if ((this.values.get(name) instanceof int[] existing) && (existing.length == values.length)) {
            System.arraycopy(values, 0, existing, 0, values.length);
        } else {
            this.values.put(name, values.clone());
        }
    }

    void remove(@NotNull String name) {
        this.values.remove(name);
    }

    void setSource(@Nullable GlslUniformSource source) {
        this.source = source;
    }

    /**
     * @param target Only contains zeros at the positions of the uniforms.
     */
    void write(@NotNull List<GlslUniform> uniforms, @NotNull ByteBuffer target) {
        for (GlslUniform uniform : uniforms) {
            uniform.setTarget(target);
            try {
                Object value = this.values.get(uniform.getName());
                if (value instanceof float[] floats) {
                    uniform.set(floats);
                } else if (value instanceof int[] ints) {
                    uniform.set(ints);
                } else if (this.source != null) {
                    this.source.provide(uniform);
                }
            } finally {
                uniform.setTarget(null);
            }
        }
    }

}
