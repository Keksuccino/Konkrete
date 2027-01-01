package de.keksuccino.persephone.hud;

import de.keksuccino.persephone.rendering.transform.GuiArea;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Ignores small movements in the area of a part, like hearts that shake or jump while the player regenerates. Otherwise, a part that is placed next to them would shake too.
 */
final class ShakeFilter {

    /** The wave of the regeneration moves hearts by this much. */
    private static final float MAX_SHAKE = 2.0F;
    /** If the area stays the same for that long, it really moved. */
    private static final long REAL_CHANGE_TIME = 1000L;

    @Nullable
    private GuiArea result;
    @Nullable
    private GuiArea last;
    private long lastChange;

    /**
     * @param time in milliseconds
     */
    @NotNull
    GuiArea filter(@NotNull GuiArea area, long time) {
        if (!area.equals(this.last)) {
            this.last = area;
            this.lastChange = time;
        }
        boolean shaking = (this.result != null) && isClose(this.result, area) && ((time - this.lastChange) < REAL_CHANGE_TIME);
        if (!shaking) this.result = area;
        return this.result;
    }

    private static boolean isClose(@NotNull GuiArea first, @NotNull GuiArea second) {
        return (Math.abs(first.x() - second.x()) <= MAX_SHAKE) && (Math.abs(first.y() - second.y()) <= MAX_SHAKE) && (Math.abs(first.right() - second.right()) <= MAX_SHAKE) && (Math.abs(first.bottom() - second.bottom()) <= MAX_SHAKE);
    }

}
