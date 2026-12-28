package de.keksuccino.persephone.level;

import org.jetbrains.annotations.NotNull;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/**
 * Decides in which structures a player is. They still count as present for some ticks after they are not found anymore, so players that walk along the border of a structure don't enter and leave it
 * all the time.
 */
final class StructurePresence<T> {

    private final int graceTicks;
    /** How many ticks ago every present structure got found the last time. */
    private final Map<T, Integer> missingTicks = new HashMap<>();

    StructurePresence(int graceTicks) {
        this.graceTicks = graceTicks;
    }

    /**
     * Has to get called in every tick.
     *
     * @return If the present structures changed.
     */
    boolean update(@NotNull Collection<T> found) {
        boolean changed = false;
        for (T structure : found) {
            // Starts at -1, because the loop below also counts this tick
            changed |= this.missingTicks.put(structure, -1) == null;
        }
        Iterator<Map.Entry<T, Integer>> iterator = this.missingTicks.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<T, Integer> entry = iterator.next();
            int ticks = entry.getValue() + 1;
            if (ticks > this.graceTicks) {
                iterator.remove();
                changed = true;
            } else {
                entry.setValue(ticks);
            }
        }
        return changed;
    }

    /**
     * @return Changes with every update.
     */
    @NotNull
    Set<T> getPresent() {
        return this.missingTicks.keySet();
    }

}
