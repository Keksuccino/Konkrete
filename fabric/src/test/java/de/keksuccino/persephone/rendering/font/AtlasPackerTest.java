package de.keksuccino.persephone.rendering.font;

import org.junit.jupiter.api.Test;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AtlasPackerTest {

    @Test
    void areasNeverOverlap() {
        AtlasPacker packer = new AtlasPacker(256, 256);
        Rectangle page = new Rectangle(256, 256);
        Random random = new Random(42L);
        List<Rectangle> areas = new ArrayList<>();
        for (int i = 0; i < 400; i++) {
            int width = 3 + random.nextInt(30);
            int height = 3 + random.nextInt(30);
            long position = packer.allocate(width, height);
            if (position == AtlasPacker.NO_SPACE) continue;
            Rectangle area = new Rectangle(AtlasPacker.x(position), AtlasPacker.y(position), width, height);
            assertTrue(page.contains(area));
            assertTrue(areas.stream().noneMatch(area::intersects));
            areas.add(area);
        }
        assertTrue(areas.size() > 40);
    }

    @Test
    void rejectsWhatDoesntFit() {
        AtlasPacker packer = new AtlasPacker(64, 64);
        assertEquals(AtlasPacker.NO_SPACE, packer.allocate(65, 4));
        assertEquals(AtlasPacker.NO_SPACE, packer.allocate(0, 4));
        assertNotEquals(AtlasPacker.NO_SPACE, packer.allocate(64, 64));
        assertEquals(AtlasPacker.NO_SPACE, packer.allocate(1, 1));
    }

    @Test
    void similarHeightsShareARow() {
        AtlasPacker packer = new AtlasPacker(128, 128);
        long first = packer.allocate(10, 14);
        long second = packer.allocate(10, 13);
        assertEquals(AtlasPacker.y(first), AtlasPacker.y(second));
        assertEquals(10, AtlasPacker.x(second));
    }

}
