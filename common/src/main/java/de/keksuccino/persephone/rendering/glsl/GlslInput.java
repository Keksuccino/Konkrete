package de.keksuccino.persephone.rendering.glsl;

import org.jetbrains.annotations.Nullable;

/**
 * What a pass sees in one of its four samplers {@code iChannel0} to {@code iChannel3}.
 *
 * <p>A buffer that renders before the pass gives its image of the current frame. The pass itself and the buffers after it give their image of the last frame, which is how shaders remember things.</p>
 */
public enum GlslInput {

    /** Nothing. The sampler shows the black and purple missing texture, and its {@code iChannelResolution} is 0. Textures that are not loaded yet and buffers without code look the same. */
    NONE(-1, null),
    /** The texture from {@link GlslShader#setTexture(int, de.keksuccino.persephone.rendering.texture.RenderableTexture)} with the same number. */
    TEXTURE_0(0, null),
    TEXTURE_1(1, null),
    TEXTURE_2(2, null),
    TEXTURE_3(3, null),
    BUFFER_A(-1, GlslPass.BUFFER_A),
    BUFFER_B(-1, GlslPass.BUFFER_B),
    BUFFER_C(-1, GlslPass.BUFFER_C),
    BUFFER_D(-1, GlslPass.BUFFER_D);

    private final int textureSlot;
    @Nullable
    private final GlslPass buffer;

    GlslInput(int textureSlot, @Nullable GlslPass buffer) {
        this.textureSlot = textureSlot;
        this.buffer = buffer;
    }

    /**
     * -1 if this is no texture.
     */
    int getTextureSlot() {
        return this.textureSlot;
    }

    @Nullable
    GlslPass getBuffer() {
        return this.buffer;
    }

}
