package de.keksuccino.persephone.hud;

import de.keksuccino.persephone.hud.weave.VanillaHudMap;
import de.keksuccino.persephone.rendering.transform.GuiArea;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UsualPlacesTest {

    /** An editor could not show a part without a place before it was visible once. */
    @Test
    void everyPartHasPlace() {
        // These only group other parts, or look different every time
        List<String> exceptions = List.of("hotbar_area", "contextual_bar", "debug_screen");
        for (String part : VanillaHudMap.getParts()) assertEquals(!exceptions.contains(part), UsualPlaces.getAll().containsKey(part), part);
        assertEquals(VanillaHudMap.getParts().size() - exceptions.size(), UsualPlaces.getAll().size());
        UsualPlaces.getAll().forEach((part, place) -> assertTrue(place.isValid(), part));
    }

    /** Mods that replace the bars above the hotbar add more rows, for example for extra hearts. These still have to belong to the hotbar. */
    @Test
    void areaOfRegionHasSpaceForMoreRows() {
        assertEquals(new GuiArea(200.0F, 301.0F, 235.0F, 60.0F), UsualPlaces.getArea(VanillaHudParts.HOTBAR_AREA, 640, 360));
        // The hotbar stays at the bottom center
        assertEquals(new GuiArea(300.0F, 441.0F, 235.0F, 60.0F), UsualPlaces.getArea(VanillaHudParts.HOTBAR_AREA, 840, 500));
        assertNull(UsualPlaces.getArea(VanillaHudParts.DEBUG_SCREEN, 640, 360));
    }

}
