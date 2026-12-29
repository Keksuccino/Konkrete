package de.keksuccino.persephone.rendering.font;

import de.keksuccino.persephone.rendering.scissor.ScissorShapes;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What a text or icon looked like when it got rendered the last time. Most texts look exactly the same in the next frame, so this can get submitted again without calculating anything.
 *
 * <p>The same text or icon can be visible at multiple places, like in a list where every entry has the same button. All of these places are a linked list, starting with the newest one.</p>
 */
final class MeshCache {

    /** Searching through more of them would take longer than building most texts again. */
    private static final int MAX_PLACES = 32;

    private final MeshParameters parameters = new MeshParameters();
    private final TextRenderState[] states;
    private final GlyphAtlas.Page[] pages;
    /** Another place with the same text. */
    @Nullable
    private MeshCache next;
    /** How many places there are from this one on. */
    private int count = 1;
    private long lastUsedNanos;

    MeshCache(@NotNull MeshParameters parameters, @NotNull TextRenderState[] states, @NotNull GlyphAtlas.Page[] pages, long nowNanos) {
        this.parameters.copyFrom(parameters);
        this.states = states;
        this.pages = pages;
        this.lastUsedNanos = nowNanos;
    }

    /**
     * Finds the mesh for exactly these parameters.
     *
     * @param first the newest mesh of the text
     */
    @Nullable
    static MeshCache find(@Nullable MeshCache first, @NotNull MeshParameters parameters, long nowNanos) {
        for (MeshCache cache = first; cache != null; cache = cache.next) {
            if (cache.use(parameters, nowNanos)) return cache;
        }
        return null;
    }

    /**
     * Puts the older meshes of the same text behind this one. The caller has to store this one as the new start of the list afterwards, or the text gets built again in every frame.
     *
     * <p>Only keeps the older ones if they are visible in the current frame too, because all others are most likely outdated, for example because the text moves. If there are too many places, all of
     * them get removed.</p>
     *
     * @param first the start of the list until now, NULL if there is none
     */
    void addTo(@Nullable MeshCache first) {
        MeshCache other = first;
        while ((other != null) && (other.lastUsedNanos != this.lastUsedNanos)) other = other.next;
        if ((other == null) || (other.count >= MAX_PLACES)) return;
        this.next = other;
        this.count = other.count + 1;
    }

    /**
     * Returns if the mesh still is the right one. Also keeps its textures alive then.
     */
    private boolean use(@NotNull MeshParameters parameters, long nowNanos) {
        if (!this.parameters.isSame(parameters)) return false;
        for (GlyphAtlas.Page page : this.pages) {
            if (page.isClosed()) return false;
        }
        for (GlyphAtlas.Page page : this.pages) {
            page.markUsed(nowNanos);
        }
        this.lastUsedNanos = nowNanos;
        return true;
    }

    int stateCount() {
        return this.states.length;
    }

    /**
     * Every frame has new scissor objects, even if they are the same as before. Scissors with a shape can look equal without being equal, so they never get reused.
     */
    @NotNull
    TextRenderState state(int index, @Nullable ScreenRectangle scissor) {
        TextRenderState state = this.states[index];
        ScreenRectangle current = state.scissorArea();
        boolean same = (scissor == current) || ((scissor != null) && scissor.equals(current) && (ScissorShapes.getShape(scissor) == null) && (ScissorShapes.getShape(current) == null));
        if (!same) {
            state = state.withScissor(scissor);
            this.states[index] = state;
        }
        return state;
    }

}
