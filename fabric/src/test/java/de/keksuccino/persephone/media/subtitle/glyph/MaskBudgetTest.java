package de.keksuccino.persephone.media.subtitle.glyph;

import de.keksuccino.persephone.media.subtitle.raster.Mask;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MaskBudgetTest {

    private static SegmentMasks create(Mask text, Mask border) {
        SegmentMasks masks = new SegmentMasks();
        masks.text = new SegmentMasks.Layer(text, 0, 0, false);
        masks.border = new SegmentMasks.Layer(border, 0, 0, false);
        return masks;
    }

    private static Mask createMask() {
        Mask mask = new Mask();
        mask.reset(0, 0, 100, 100);
        return mask;
    }

    @Test
    void sharedMasksOnlyCountOnce() {
        Mask shared = createMask();
        MaskBudget budget = new MaskBudget(shared.getMemorySize() * 3);
        budget.nextFrame();
        for (int i = 0; i < 10; i++) assertTrue(budget.accept(create(shared, shared)));
        assertTrue(budget.accept(create(shared, createMask())));
        assertTrue(budget.accept(create(shared, createMask())));
        assertFalse(budget.accept(create(shared, createMask())));
        // The ones that are there already still fit
        assertTrue(budget.accept(create(shared, shared)));
        budget.nextFrame();
        assertTrue(budget.accept(create(createMask(), createMask())));
        assertFalse(budget.accept(create(createMask(), createMask())));
    }

}
