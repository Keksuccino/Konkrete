package de.keksuccino.persephone.hud.render;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Changes things that have no vertices, because their mod keeps them in its own buffers on the GPU, like the HUDs of OneConfig. Vanilla gives one matrix and one color to the shaders of the whole GUI, so the draws
 * of these things just get other ones.
 */
@ApiStatus.Internal
public final class GpuMeshes {

    /** Classes of elements that didn't add any vertices once. Without knowing that before, they could end up in the same draw as something else. */
    private static final Set<Class<?>> KNOWN_CLASSES = new HashSet<>();
    /** All draws of the current frame that need other uniforms. Empty most of the time. */
    private static final Map<Object, ChangedDraw> DRAWS = new IdentityHashMap<>();

    /** How the draw that elements get added to right now is different, or NULL for normal ones. */
    @Nullable
    private static PartTransform drawTransform;
    /** The same while the GPU commands for the draw get created. */
    @Nullable
    private static PartTransform runningTransform;

    private GpuMeshes() {
    }

    public static void startFrame() {
        DRAWS.clear();
        drawTransform = null;
        runningTransform = null;
    }

    // ---------------------------------------- Meshes ----------------------------------------

    static boolean needsOwnDraw(@NotNull GuiElementRenderState element, @Nullable PartTransform transform) {
        return drawTransform != (((transform != null) && KNOWN_CLASSES.contains(element.getClass())) ? transform : null);
    }

    /**
     * Has to get called after every element in a part that looks different.
     *
     * @param draw the draw that the element belongs to
     */
    static void onElement(@NotNull GuiElementRenderState element, @NotNull Object draw, @Nullable PartTransform transform, boolean hasVertices) {
        drawTransform = null;
        if ((transform == null) || hasVertices || KNOWN_CLASSES.add(element.getClass())) return;
        DRAWS.put(draw, new ChangedDraw(transform, FadeMode.of(element.pipeline().pipeline())));
        drawTransform = transform;
    }

    // ---------------------------------------- Draws ----------------------------------------

    /**
     * Has to get called before a render pass, because nothing can get uploaded while one is running.
     */
    public static void upload() {
        for (ChangedDraw draw : DRAWS.values()) if (draw.uniform == null) draw.uniform = draw.transform.createUniform(draw.mode);
    }

    /**
     * Returns the {@code DynamicTransforms} for a draw, or NULL if it needs the normal ones. Call {@link #finishDraw()} after it.
     */
    @Nullable
    public static GpuBufferSlice startDraw(@NotNull Object draw) {
        ChangedDraw changed = DRAWS.isEmpty() ? null : DRAWS.get(draw);
        if (changed == null) return null;
        runningTransform = changed.transform;
        return changed.uniform;
    }

    public static void finishDraw() {
        runningTransform = null;
    }

    /**
     * Mods that execute their draws on their own also use their own scissor for that, which nobody moved until now.
     */
    @NotNull
    public static ScreenRectangle transformScissor(@NotNull ScreenRectangle scissor) {
        ScreenRectangle transformed = (runningTransform != null) ? runningTransform.transformScissor(scissor) : scissor;
        return (transformed != null) ? transformed : scissor;
    }

    private static final class ChangedDraw {

        private final PartTransform transform;
        private final FadeMode mode;
        @Nullable
        private GpuBufferSlice uniform;

        private ChangedDraw(@NotNull PartTransform transform, @NotNull FadeMode mode) {
            this.transform = transform;
            this.mode = mode;
        }

    }

}
