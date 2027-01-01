package de.keksuccino.persephone.hud;

import de.keksuccino.persephone.rendering.transform.GuiArea;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ShakeFilterTest {

    private static final GuiArea NORMAL = new GuiArea(100.0F, 300.0F, 81.0F, 9.0F);
    private static final GuiArea SHAKEN = new GuiArea(100.0F, 299.0F, 81.0F, 11.0F);

    private final ShakeFilter filter = new ShakeFilter();

    @Test
    void smallMovementsChangeNothing() {
        for (int time = 0; time < 5000; time += 50) assertEquals(NORMAL, this.filter.filter(((time / 50) % 2 == 0) ? NORMAL : SHAKEN, time));
    }

    @Test
    void realMovementsApply() {
        GuiArea far = new GuiArea(100.0F, 200.0F, 81.0F, 9.0F);
        this.filter.filter(NORMAL, 0L);
        assertEquals(far, this.filter.filter(far, 50L));
        // Also small ones, as soon as they stay
        this.filter.filter(SHAKEN, 100L);
        assertEquals(SHAKEN, this.filter.filter(SHAKEN, 2000L));
    }

}
