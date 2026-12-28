package de.keksuccino.persephone.rendering.glsl;

import de.keksuccino.persephone.rendering.texture.RenderableTexture;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * The textures that a mod gave to a shader. All passes of a frame get the same ones, even if a texture changes in between, for example because it's a video.
 */
final class GlslTextures {

    private static final Logger LOGGER = LogManager.getLogger();

    private final RenderableTexture[] slots = new RenderableTexture[GlslCode.CHANNEL_COUNT];
    private final Map<String, RenderableTexture> named = new HashMap<>();
    private final GlslTexture[] currentSlots = new GlslTexture[GlslCode.CHANNEL_COUNT];
    private final Map<String, GlslTexture> currentNamed = new HashMap<>();
    @Nullable
    private GlslTexture missing;
    private boolean failed;

    void setSlot(int slot, @Nullable RenderableTexture texture) {
        this.slots[Objects.checkIndex(slot, this.slots.length)] = texture;
    }

    void setNamed(@NotNull String sampler, @Nullable RenderableTexture texture) {
        if (texture != null) {
            this.named.put(sampler, texture);
        } else {
            this.named.remove(sampler);
        }
    }

    /**
     * Has to get called at the start of every frame.
     */
    void update() {
        this.missing = GlslTexture.missing();
        for (int i = 0; i < this.slots.length; i++) {
            this.currentSlots[i] = this.resolve(this.slots[i]);
        }
        this.currentNamed.clear();
        this.named.forEach((sampler, texture) -> this.currentNamed.put(sampler, this.resolve(texture)));
    }

    @NotNull
    private GlslTexture resolve(@Nullable RenderableTexture texture) {
        GlslTexture missing = this.getMissing();
        if (texture == null) return missing;
        try {
            return GlslTexture.of(texture, missing);
        } catch (RuntimeException ex) {
            // This would come back in every frame
            if (!this.failed) LOGGER.error("[PERSEPHONE] Failed to get a texture for a GLSL shader!", ex);
            this.failed = true;
            return missing;
        }
    }

    @NotNull
    GlslTexture getMissing() {
        return Objects.requireNonNull(this.missing);
    }

    @NotNull
    GlslTexture getSlot(int slot) {
        return this.currentSlots[slot];
    }

    /**
     * Samplers with an own name that have no texture show the same as {@code iChannel0}.
     */
    @NotNull
    GlslTexture getSampler(@NotNull String sampler, @Nullable GlslTexture @NotNull [] channels) {
        int channel = GlslInterface.CHANNELS.indexOf(sampler);
        if (channel < 0) {
            GlslTexture texture = this.currentNamed.get(sampler);
            if (texture != null) return texture;
            channel = 0;
        }
        return Objects.requireNonNull(channels[channel]);
    }

}
