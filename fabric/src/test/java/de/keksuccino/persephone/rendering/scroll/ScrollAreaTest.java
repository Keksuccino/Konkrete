package de.keksuccino.persephone.rendering.scroll;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScrollAreaTest {

    /** The inner area is 100 pixels wide and 100 pixels high, and starts at 11. */
    private final ScrollArea area = new ScrollArea(10.0F, 10.0F, 102.0F, 102.0F);
    private final List<String> clicks = new ArrayList<>();

    private record Entry(String name, float width, float height, List<String> clicks) implements ScrollAreaEntry {

        @Override
        public float getWidth() {
            return this.width;
        }

        @Override
        public float getHeight() {
            return this.height;
        }

        @Override
        public void render(@NotNull GuiGraphicsExtractor graphics, @NotNull ScrollArea area, float x, float y, int mouseX, int mouseY) {
        }

        @Override
        public boolean mouseClicked(@NotNull MouseButtonEvent event, boolean doubleClick) {
            return this.clicks.add(this.name);
        }

    }

    @BeforeEach
    void addEntries() {
        this.area.addEntry(new Entry("first", 50.0F, 90.0F, this.clicks)).addEntry(new Entry("second", 50.0F, 210.0F, this.clicks));
        this.area.updateLayout();
    }

    private static MouseButtonEvent left(double x, double y) {
        return new MouseButtonEvent(x, y, new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0));
    }

    @Test
    void wheelScrollsAsFarAsItGotTurned() {
        ScrollBar bar = this.area.getVerticalBar();
        assertEquals(200.0F, bar.getMaxOffset());
        assertTrue(this.area.mouseScrolled(50.0D, 50.0D, 0.0D, -1.0D));
        assertEquals(50.0F, bar.getOffset());
        assertTrue(this.area.mouseScrolled(50.0D, 50.0D, 0.0D, -0.5D));
        assertEquals(75.0F, bar.getOffset());
        assertTrue(this.area.mouseScrolled(50.0D, 50.0D, 0.0D, 10.0D));
        assertEquals(0.0F, bar.getOffset());
        // Nothing to scroll sideways, and nothing next to the area
        assertFalse(this.area.mouseScrolled(50.0D, 50.0D, 1.0D, 0.0D));
        assertFalse(this.area.mouseScrolled(5.0D, 50.0D, 0.0D, -1.0D));
        this.area.setScrollingEnabled(false);
        assertFalse(this.area.mouseScrolled(50.0D, 50.0D, 0.0D, -1.0D));
    }

    @Test
    void grabberFollowsTheMouseUntilItGetsReleased() {
        ScrollBar bar = this.area.getVerticalBar();
        // The bar is 5 pixels wide and 2 pixels away from the edge. Its grabber can move by 90 - 40 pixels.
        assertFalse(this.area.mouseClicked(left(102.0D, 12.0D), false));
        assertTrue(this.area.mouseClicked(left(105.0D, 20.0D), false));
        assertTrue(this.area.mouseDragged(left(500.0D, 45.0D), 0.0D, 25.0D));
        assertEquals(100.0F, bar.getOffset(), 0.01F);
        assertFalse(this.area.mouseScrolled(50.0D, 50.0D, 0.0D, -1.0D));
        this.area.mouseDragged(left(500.0D, 1000.0D), 0.0D, 955.0D);
        assertEquals(200.0F, bar.getOffset());
        assertTrue(this.area.mouseReleased(left(500.0D, 1000.0D)));
        assertFalse(this.area.mouseDragged(left(500.0D, 0.0D), 0.0D, -1000.0D));
        assertEquals(200.0F, bar.getOffset());
        assertEquals(List.of(), this.clicks);
    }

    @Test
    void clicksReachTheVisiblePartOfEntries() {
        this.area.mouseClicked(left(20.0D, 95.0D), false);
        this.area.getVerticalBar().setOffset(10.0F);
        this.area.mouseClicked(left(20.0D, 95.0D), false);
        // The border and the space next to it cut off the content
        assertFalse(this.area.mouseClicked(left(20.0D, 12.0D), false));
        assertFalse(this.area.mouseClicked(left(20.0D, 111.0D), false));
        assertEquals(List.of("first", "second"), this.clicks);
    }

    @Test
    void offsetStaysPossibleWhenTheContentChanges() {
        ScrollBar bar = this.area.getVerticalBar();
        int[] calls = {0};
        bar.setScrollListener(() -> calls[0]++);
        bar.setOffset(150.0F);
        this.area.addEntry(new Entry("third", 200.0F, 100.0F, this.clicks));
        this.area.updateLayout();
        assertEquals(150.0F, bar.getOffset());
        assertEquals(100.0F, this.area.getHorizontalBar().getMaxOffset());
        this.area.clearEntries();
        this.area.updateLayout();
        assertEquals(0.0F, bar.getOffset());
        assertFalse(bar.isScrollable());
        assertEquals(2, calls[0]);
    }

    @Test
    void offsetCanGetSetBeforeTheContentIsKnown() {
        ScrollBar bar = new ScrollBar(ScrollBar.Direction.VERTICAL);
        bar.setOffset(70.0F);
        assertEquals(70.0F, bar.getOffset());
        assertFalse(bar.isScrollable());
        bar.setContent(100.0F, 150.0F);
        assertEquals(50.0F, bar.getOffset());
    }

}
