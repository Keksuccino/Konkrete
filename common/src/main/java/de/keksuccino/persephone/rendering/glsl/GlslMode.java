package de.keksuccino.persephone.rendering.glsl;

/**
 * Which function of the code draws the pixels. Shaders can contain both, and some only work with one of them.
 */
public enum GlslMode {

    /** Uses {@code mainImage}, and {@code main} if there is no {@code mainImage} or if it doesn't compile. */
    AUTO,
    /** Uses {@code main}, and {@code mainImage} if there is no {@code main} or if it doesn't compile. */
    AUTO_PREFER_MAIN,
    /** Only uses {@code void mainImage(out vec4 color, in vec2 position)}, the function of all shaders from Shadertoy. */
    SHADERTOY,
    /** Only uses {@code void main()}. It writes the color into {@code gl_FragColor} or into its own {@code out vec4}. */
    MAIN;

    boolean allowsMain() {
        return this != SHADERTOY;
    }

    boolean allowsShadertoy() {
        return this != MAIN;
    }

}
