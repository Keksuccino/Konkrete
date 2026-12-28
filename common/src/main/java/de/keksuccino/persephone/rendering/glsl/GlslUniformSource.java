package de.keksuccino.persephone.rendering.glsl;

import org.jetbrains.annotations.NotNull;

/**
 * Gives the uniforms of a shader their values, for shaders that come from users and can declare uniforms the mod doesn't know in advance:
 *
 * <pre>{@code
 * shader.setUniformSource(uniform -> {
 *     Variable variable = this.variables.get(uniform.getName());
 *     if (variable != null) uniform.set(variable.asFloat());
 * });
 * }</pre>
 */
@FunctionalInterface
public interface GlslUniformSource {

    /**
     * Gets called in every frame for every uniform of the shader without a value from {@link GlslShader#setUniform}, so it should be fast. Uniforms that don't get set are 0.
     *
     * @param uniform Only valid during the call, don't keep it.
     */
    void provide(@NotNull GlslUniform uniform);

}
