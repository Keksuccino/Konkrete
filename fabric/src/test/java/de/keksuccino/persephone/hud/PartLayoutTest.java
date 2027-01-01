package de.keksuccino.persephone.hud;

import de.keksuccino.persephone.rendering.transform.GuiAnchor;
import de.keksuccino.persephone.rendering.transform.GuiArea;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import java.util.Arrays;
import java.util.List;
import java.util.function.UnaryOperator;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PartLayoutTest {

    private static final float SCREEN_WIDTH = 640.0F;
    private static final float SCREEN_HEIGHT = 360.0F;
    /** At the bottom center, like the hotbar. */
    private static final GuiArea HOTBAR = new GuiArea(229.0F, 338.0F, 182.0F, 22.0F);
    private static final HudPart OTHER = new HudPart(Identifier.fromNamespaceAndPath("test", "other"));

    @NotNull
    private static ActiveChange change(@NotNull UnaryOperator<HudChange> setup) {
        HudChange.Values values = setup.apply(new HudChange(Identifier.fromNamespaceAndPath("test", "change"), OTHER, null)).getValues();
        return new ActiveChange(values, values, 1.0F, 1.0F);
    }

    @NotNull
    private static PartLayout calculate(@NotNull GuiArea area, @Nullable PartLayout parent, @NotNull ActiveChange... changes) {
        PartLayout layout = new PartLayout();
        layout.calculate(area, Arrays.asList(changes), parent, true, SCREEN_WIDTH, SCREEN_HEIGHT, part -> (part == OTHER) ? new GuiArea(10.0F, 20.0F, 100.0F, 50.0F) : null);
        return layout;
    }

    private static void assertArea(float x, float y, float width, float height, @NotNull PartLayout layout) {
        GuiArea area = layout.getArea();
        assertEquals(List.of(x, y, width, height), List.of(round(area.x()), round(area.y()), round(area.width()), round(area.height())));
    }

    private static float round(float value) {
        return Math.round(value * 100.0F) / 100.0F;
    }

    @Test
    void scaledPartsStayAtTheirEdgeOfTheScreen() {
        assertArea(138.0F, 316.0F, 364.0F, 44.0F, calculate(HOTBAR, null, change(c -> c.scale(2.0F))));
        assertArea(229.0F, 338.0F, 364.0F, 44.0F, calculate(HOTBAR, null, change(c -> c.scale(2.0F).pivot(GuiAnchor.TOP_LEFT))));
    }

    @Test
    void placeReplacesTheOriginalOneAndOffsetsAddUp() {
        assertArea(453.0F, 5.0F, 182.0F, 22.0F, calculate(HOTBAR, null, change(c -> c.moveTo(GuiAnchor.TOP_RIGHT, -5.0F, 5.0F))));
        assertArea(226.0F, 334.0F, 182.0F, 22.0F, calculate(HOTBAR, null, change(c -> c.moveBy(-5.0F, 0.0F)), change(c -> c.moveBy(2.0F, -4.0F))));
    }

    @Test
    void partCanBeNextToAnotherOne() {
        ActiveChange below = change(c -> c.moveTo(OTHER, GuiAnchor.BOTTOM_LEFT, GuiAnchor.TOP_LEFT, 0.0F, 3.0F));
        assertArea(10.0F, 73.0F, 182.0F, 22.0F, calculate(HOTBAR, null, below));
    }

    /** The other part isn't visible, so there is no place next to it. */
    @Test
    void missingNeighborChangesNothing() {
        HudPart missing = new HudPart(Identifier.fromNamespaceAndPath("test", "missing"));
        assertArea(229.0F, 338.0F, 182.0F, 22.0F, calculate(HOTBAR, null, change(c -> c.moveTo(missing, GuiAnchor.BOTTOM_LEFT, GuiAnchor.TOP_LEFT, 0.0F, 3.0F))));
    }

    @Test
    void childFollowsItsParent() {
        PartLayout parent = calculate(HOTBAR, null, change(c -> c.scale(2.0F).moveBy(0.0F, -10.0F).opacity(0.5F)));
        PartLayout child = calculate(new GuiArea(229.0F, 338.0F, 20.0F, 20.0F), parent, change(c -> c.opacity(0.5F)));
        assertArea(138.0F, 306.0F, 40.0F, 40.0F, child);
        assertEquals(0.25F, child.opacity, 0.001F);
        assertEquals(2.0F, child.totalScaleX, 0.001F);
    }

    @Test
    void rotatedPartOnlyContainsPointsThatAreReallyInIt() {
        PartLayout layout = calculate(new GuiArea(100.0F, 100.0F, 100.0F, 10.0F), null, change(c -> c.rotate(90.0F)));
        assertTrue(layout.contains(150.0D, 60.0D));
        assertFalse(layout.contains(110.0D, 105.0D));
    }

    @Test
    void keepsPartsOnTheScreen() {
        assertArea(458.0F, 0.0F, 182.0F, 22.0F, calculate(HOTBAR, null, change(c -> c.moveBy(1000.0F, -1000.0F).keepOnScreen())));
    }

    @Test
    void lastChangeDecidesAboutTheVisibility() {
        ActiveChange hide = change(HudChange::hide);
        ActiveChange show = change(HudChange::show);
        assertTrue(PartLayout.isHidden(List.of(hide)));
        assertTrue(PartLayout.isHidden(List.of(hide, change(c -> c.moveBy(1.0F, 1.0F)))));
        assertFalse(PartLayout.isHidden(List.of(hide, show)));
        // Halfway through the animation, it's still there
        assertFalse(PartLayout.isHidden(List.of(new ActiveChange(hide.to(), hide.to(), 1.0F, 0.5F))));
    }

    @Test
    void weightOfAChangeMixesWithTheOriginalPlace() {
        HudChange.Values values = change(c -> c.moveTo(GuiAnchor.TOP_LEFT, 0.0F, 0.0F).moveBy(0.0F, 10.0F)).to();
        assertArea(114.5F, 174.0F, 182.0F, 22.0F, calculate(HOTBAR, null, new ActiveChange(values, values, 1.0F, 0.5F)));
    }

}
