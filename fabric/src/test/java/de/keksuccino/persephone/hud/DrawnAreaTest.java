package de.keksuccino.persephone.hud;

import de.keksuccino.persephone.rendering.transform.GuiArea;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DrawnAreaTest {

    private final DrawnArea area = new DrawnArea();

    @Test
    void growsWithEverythingThatGetsDrawn() {
        this.area.start(10.0F, 10.0F, 20.0F, 20.0F, 640, 360);
        this.area.add(new ScreenRectangle(5, 15, 10, 30));
        assertEquals(new GuiArea(5.0F, 10.0F, 15.0F, 35.0F), this.area.toGuiArea());
    }

    @Test
    void ignoresWhatIsOutsideOfTheScreen() {
        this.area.start(-40.0F, -10.0F, 100.0F, 50.0F, 640, 360);
        assertEquals(new GuiArea(0.0F, 0.0F, 100.0F, 50.0F), this.area.toVisibleGuiArea());
        this.area.start(-40.0F, 10.0F, -10.0F, 50.0F, 640, 360);
        assertEquals(new GuiArea(-40.0F, 10.0F, 30.0F, 40.0F), this.area.toVisibleGuiArea());
    }

    @Test
    void staysAtItsEdgeIfTheWindowChanges() {
        this.area.start(600.0F, 320.0F, 630.0F, 350.0F, 640, 360);
        assertEquals(new GuiArea(360.0F, 140.0F, 30.0F, 30.0F), this.area.moveToScreen(this.area.toGuiArea(), 400, 180));
        this.area.start(310.0F, 5.0F, 330.0F, 15.0F, 640, 360);
        assertEquals(new GuiArea(190.0F, 5.0F, 20.0F, 10.0F), this.area.moveToScreen(this.area.toGuiArea(), 400, 180));
    }

    @Test
    void alwaysCoversTheWholeScreen() {
        this.area.start(0.0F, -22.0F, 640.0F, 382.0F, 640, 360);
        assertEquals(new GuiArea(0.0F, 0.0F, 1280.0F, 720.0F), this.area.moveToScreen(this.area.toVisibleGuiArea(), 1280, 720));
    }

    @Test
    void canGetRestored() {
        this.area.start(600.0F, 320.0F, 630.0F, 350.0F, 640, 360);
        PartPlace place = this.area.toPlace();
        assertEquals(new PartPlace(600.0F, 320.0F, 30.0F, 30.0F, 640, 360), place);
        assertTrue(place.isValid());
        assertFalse(new PartPlace(0.0F, Float.NaN, 10.0F, 10.0F, 640, 360).isValid());
        assertFalse(new PartPlace(0.0F, 0.0F, 10.0F, 10.0F, 0, 360).isValid());
    }

    @Test
    void firstRealAreaReplacesTheVagueOne() {
        this.area.startVague(new ScreenRectangle(0, 0, 640, 360), 640, 360);
        assertFalse(this.area.isFullscreen());
        this.area.add(new ScreenRectangle(500, 10, 100, 100));
        this.area.add(new ScreenRectangle(520, 110, 60, 10));
        assertFalse(this.area.isFullscreen());
        assertEquals(new GuiArea(500.0F, 10.0F, 100.0F, 110.0F), this.area.toGuiArea());
    }

    @Test
    void smallThingsInAllCornersAreNotFullscreen() {
        this.area.start(0.0F, 0.0F, 20.0F, 20.0F, 640, 360);
        this.area.add(new ScreenRectangle(620, 340, 20, 20));
        assertFalse(this.area.isFullscreen());
        this.area.add(new ScreenRectangle(-10, -10, 800, 500));
        assertTrue(this.area.isFullscreen());
    }

}
