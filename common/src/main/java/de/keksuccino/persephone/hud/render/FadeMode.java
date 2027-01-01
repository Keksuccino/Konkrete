package de.keksuccino.persephone.hud.render;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.BlendFactor;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import org.jetbrains.annotations.NotNull;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Which channels of a vertex color have to get smaller to make something transparent. That depends on how the pipeline mixes the color with what is already on the screen. With the wrong channels, items would get
 * brighter instead of transparent, and the crosshair would not fade at all.
 */
enum FadeMode {

    /** Normal textures and texts. The pipeline multiplies the color with its alpha on its own. */
    ALPHA(false, true),
    /** Items, entities and everything else that gets rendered into a texture first. The color already is multiplied with its alpha. */
    PREMULTIPLIED(true, true),
    /** The crosshair, the vignette and other things that only use the color, and ignore the alpha. */
    COLOR(true, false),
    /** The pipeline replaces what is on the screen, so nothing can be transparent. */
    NONE(false, false);

    /** Only gets used by the render thread. Mods create all of their pipelines once, so this stays small. */
    private static final Map<RenderPipeline, FadeMode> MODES = new IdentityHashMap<>();

    final boolean fadesColor;
    final boolean fadesAlpha;

    FadeMode(boolean fadesColor, boolean fadesAlpha) {
        this.fadesColor = fadesColor;
        this.fadesAlpha = fadesAlpha;
    }

    @NotNull
    static FadeMode of(@NotNull RenderPipeline pipeline) {
        FadeMode mode = MODES.get(pipeline);
        if (mode == null) MODES.put(pipeline, mode = find(pipeline));
        return mode;
    }

    @NotNull
    private static FadeMode find(@NotNull RenderPipeline pipeline) {
        var targets = pipeline.getColorTargetStates();
        if (targets.isEmpty() || (targets.getFirst() == null) || targets.getFirst().blendFunction().isEmpty()) return NONE;
        BlendFunction blend = targets.getFirst().blendFunction().get();
        if (blend.color().sourceFactor() == BlendFactor.SRC_ALPHA) return ALPHA;
        return (blend.color().destFactor() == BlendFactor.ONE_MINUS_SRC_ALPHA) ? PREMULTIPLIED : COLOR;
    }

}
