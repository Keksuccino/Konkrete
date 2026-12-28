package de.keksuccino.persephone.rendering;

import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GuiRenderActionQueueTest {

    private final List<String> log = new ArrayList<>();
    private final GuiRenderActionQueue queue = new GuiRenderActionQueue();

    @Test
    void framesWithoutActionsExecuteEveryRangeAtOnce() {
        this.execute(0, 7);
        this.execute(7, 7);
        assertEquals(List.of("0-7", "7-7"), this.log);
    }

    @Test
    void actionsRunBetweenTheDraws() {
        this.add("a", 2);
        this.add("b", 5);
        this.execute(0, 7);
        assertEquals(List.of("0-2", "a", "3-5", "b", "6-7"), this.log);
    }

    @Test
    void rangesWithoutDrawsDoNotCostARenderPass() {
        this.add("a", 0);
        this.add("b", 1);
        this.add("c", 3);
        this.execute(0, 4);
        assertEquals(List.of("a", "b", "2-3", "c"), this.log);
    }

    @Test
    void otherModsCanStillSeeEmptyRanges() {
        this.add("a", 0);
        this.add("b", 1);
        this.queue.execute(0, 2, true, (start, end) -> this.log.add(start + "-" + end));
        assertEquals(List.of("0-0", "a", "1-1", "b", "2-2"), this.log);
    }

    @Test
    void actionsOnlyRunOnTheirSideOfTheMenuBlur() {
        // Both sides only have actions, so nothing but their empty draws makes Minecraft execute the sides
        this.add("before", 0);
        this.add("after", 1);
        this.execute(0, 1);
        this.log.add("blur");
        this.execute(1, 2);
        assertEquals(List.of("before", "blur", "after"), this.log);
    }

    @Test
    void clearingForgetsTheActions() {
        this.add("a", 0);
        this.queue.clear();
        this.execute(0, 1);
        assertEquals(List.of("0-1"), this.log);
    }

    private void add(String name, int drawIndex) {
        this.queue.add(new LoggingAction(name, this.log, ScreenRectangle.empty()), drawIndex);
    }

    private void execute(int startIndex, int endIndex) {
        this.queue.execute(startIndex, endIndex, false, (start, end) -> this.log.add(start + "-" + end));
    }

    private record LoggingAction(String name, List<String> log, ScreenRectangle bounds) implements GuiRenderAction {

        @Override
        public void execute() {
            this.log.add(this.name);
        }

    }

}
