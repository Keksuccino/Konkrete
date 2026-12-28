package de.keksuccino.persephone.rendering;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;

/**
 * Remembers where the {@link GuiRenderAction}s of a frame have to run. The mixin of the GUI renderer uses this.
 *
 * <p>Minecraft first turns all elements into a list of draws and then executes ranges of it. Every action has an empty draw in that list, which Minecraft skips, but which keeps the place of the action.
 * It also makes sure that Minecraft doesn't leave out the parts before and after the blur of menus when there is nothing in them except for actions.</p>
 */
@ApiStatus.Internal
public final class GuiRenderActionQueue {

    private final List<GuiRenderAction> actions = new ArrayList<>();
    private final IntList drawIndices = new IntArrayList();

    /**
     * Actions have to get added in the order they run in.
     *
     * @param drawIndex the index of the empty draw of the action
     */
    public void add(@NotNull GuiRenderAction action, int drawIndex) {
        this.actions.add(action);
        this.drawIndices.add(drawIndex);
    }

    public void clear() {
        this.actions.clear();
        this.drawIndices.clear();
    }

    /**
     * Executes the draws of a range and all actions in between. Without actions, this executes the whole range at once.
     *
     * @param startIndex the first draw
     * @param endIndex the first draw that isn't part of the range anymore
     * @param executeEmptyRanges if ranges without draws should get executed too. Each of them costs a render pass.
     */
    public void execute(int startIndex, int endIndex, boolean executeEmptyRanges, @NotNull DrawRangeExecutor executor) {
        int nextIndex = startIndex;
        for (int i = 0; i < this.actions.size(); i++) {
            int actionIndex = this.drawIndices.getInt(i);
            if ((actionIndex < startIndex) || (actionIndex >= endIndex)) continue;
            if ((nextIndex < actionIndex) || executeEmptyRanges) executor.execute(nextIndex, actionIndex);
            this.actions.get(i).execute();
            nextIndex = actionIndex + 1;
        }
        if ((nextIndex == startIndex) || (nextIndex < endIndex) || executeEmptyRanges) executor.execute(nextIndex, endIndex);
    }

    @FunctionalInterface
    public interface DrawRangeExecutor {

        void execute(int startIndex, int endIndex);

    }

}
