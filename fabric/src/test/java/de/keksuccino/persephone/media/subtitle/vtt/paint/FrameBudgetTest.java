package de.keksuccino.persephone.media.subtitle.vtt.paint;

import de.keksuccino.persephone.media.subtitle.glyph.SegmentMasks;
import de.keksuccino.persephone.media.subtitle.raster.Canvas;
import de.keksuccino.persephone.media.subtitle.raster.Mask;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FrameBudgetTest {

    private static final int RED = 0xFFFF0000;

    private final FrameBudget budget = new FrameBudget();
    private final Canvas canvas = new Canvas();

    FrameBudgetTest() {
        this.budget.setCanvas(1000, 1000);
        this.budget.nextFrame();
    }

    private CuePicture fill(int rectangles, int size) {
        CuePicture picture = new CuePicture(this.budget);
        for (int i = 0; i < rectangles; i++) picture.addRectangle(0, 0, size, size, RED);
        return picture;
    }

    private boolean isEmpty(CuePicture picture) {
        this.canvas.begin(10, 10);
        picture.draw(this.canvas, 0, 0);
        return this.canvas.finish().isEmpty();
    }

    @Test
    void picturesThatNeedTooMuchDisappear() {
        CuePicture small = this.fill(1000, 1000);
        CuePicture large = this.fill(1500, 1000);
        assertFalse(small.isTooLarge());
        assertTrue(large.isTooLarge());
        assertFalse(this.isEmpty(small));
        assertTrue(this.isEmpty(large));
        // It took nothing away from the next one, although it was nearly complete
        assertFalse(this.fill(900, 1000).isTooLarge());
        assertTrue(this.fill(900, 1000).isTooLarge());
        // Tiny things aren't for free either
        assertTrue(this.fill(1_000_000, 1).isTooLarge());
    }

    @Test
    void sharedMasksNeedNoMemoryButTime() {
        Mask mask = new Mask();
        mask.reset(0, 0, 1000, 1000);
        SegmentMasks masks = new SegmentMasks();
        masks.shadow = new SegmentMasks.Layer(mask, 0, 0, true);
        CuePicture picture = new CuePicture(this.budget);
        for (int i = 0; i < 3000; i++) {
            assertEquals(!picture.isTooLarge(), picture.addMasks(masks));
            picture.addMask(new PlacedMasks(masks, 0, 0), masks.shadow, RED);
            if (i == 1000) assertFalse(picture.isTooLarge());
        }
        assertTrue(picture.isTooLarge());
    }

    @Test
    void everyFrameStartsFromTheBeginning() {
        CuePicture first = this.fill(1200, 1000);
        this.budget.nextFrame();
        CuePicture second = this.fill(1200, 1000);
        // There was only space for each of them alone
        assertFalse(first.isTooLarge() || second.isTooLarge());
        for (int frame = 0; frame < 5; frame++) {
            this.budget.nextFrame();
            first.count();
            assertFalse(first.isTooLarge());
        }
        second.count();
        assertTrue(second.isTooLarge());
        assertTrue(this.isEmpty(second));
        // It stays invisible, and needs nothing anymore
        second.count();
        assertFalse(this.fill(700, 1000).isTooLarge());
    }

    @Test
    void onlyCountsWhatIsOnTheCanvas() {
        assertEquals(this.budget.getCost(1000, 1000), this.budget.getCost(Integer.MAX_VALUE, Integer.MAX_VALUE));
        assertTrue(this.budget.getCost(0, 0) > 0L);
        assertEquals(this.budget.getCost(0, 0), this.budget.getCost(-5, -5));
    }

    @Test
    void groupsCostAsMuchAsTheirContent() {
        CuePicture empty = new CuePicture(this.budget);
        for (int i = 0; i < 10_000; i++) {
            empty.beginGroup();
            empty.endGroup(128);
        }
        assertFalse(empty.isTooLarge());
        this.budget.nextFrame();
        CuePicture full = new CuePicture(this.budget);
        for (int i = 0; i < 2500; i++) full.beginGroup();
        full.addRectangle(0, 0, 1000, 1000, RED);
        assertFalse(full.isTooLarge());
        // All of them contain the rectangle
        for (int i = 0; i < 2500; i++) full.endGroup(128);
        assertTrue(full.isTooLarge());
    }

    @Test
    void decorationsLeaveSpaceForTheText() {
        CuePicture picture = this.fill(900, 1000);
        assertTrue(picture.canDecorate(400L, 1000, 1000));
        assertFalse(picture.canDecorate(700L, 1000, 1000));
        assertFalse(picture.canDecorate(100_000_000L, 1, 1));
        assertFalse(this.fill(3000, 1000).canDecorate(0L, 1, 1));
    }

}
