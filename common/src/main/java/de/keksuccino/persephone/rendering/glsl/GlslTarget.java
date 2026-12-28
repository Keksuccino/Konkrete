package de.keksuccino.persephone.rendering.glsl;

/**
 * Where the pixels of a pass go to, which decides about the code around the code of the pass.
 *
 * <p>Nothing has to get flipped on Vulkan: Minecraft renders the first row of its render targets at the bottom on both backends, which is what shaders expect, and only flips the picture when it shows it.</p>
 *
 * @param image False for buffers.
 * @param blend If the pass blends its pixels over what is already there. Only the image does that.
 * @param cornerRadii If the pass cuts its corners. Only the image does that.
 */
record GlslTarget(boolean vulkan, boolean image, boolean blend, boolean cornerRadii) {

    /**
     * Blending is the only way to cut corners, so it also has to be active for shaders that don't want it. They get a solid background instead.
     */
    boolean usesBlending() {
        return this.blend || this.cornerRadii;
    }

}
