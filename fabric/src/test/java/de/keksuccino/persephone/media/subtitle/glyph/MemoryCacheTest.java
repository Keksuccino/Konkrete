package de.keksuccino.persephone.media.subtitle.glyph;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MemoryCacheTest {

    private static final int LIMIT = 100000;

    @Test
    void removesWhatWasNotUsedForTheLongestTime() {
        MemoryCache<Integer, String> cache = new MemoryCache<>(LIMIT);
        for (int i = 0; i < 50; i++) {
            cache.nextFrame();
            cache.put(i, "Value", 10000);
            // The first one is always in use
            assertNotNull(cache.get(0));
            assertTrue(cache.getSize() <= (LIMIT + 11000));
        }
        cache.nextFrame();
        assertTrue(cache.getSize() <= LIMIT);
        assertNotNull(cache.get(0));
        assertNotNull(cache.get(49));
        assertNull(cache.get(30));
    }

    @Test
    void keepsEverythingThatTheLastFrameNeeded() {
        MemoryCache<Integer, String> cache = new MemoryCache<>(LIMIT);
        cache.nextFrame();
        for (int i = 0; i < 30; i++) cache.put(i, "Value", 10000);
        cache.nextFrame();
        for (int i = 0; i < 30; i++) assertNotNull(cache.get(i));
        cache.nextFrame();
        cache.nextFrame();
        assertTrue(cache.getSize() <= LIMIT);
        cache.clear();
        assertEquals(0, cache.getSize());
        assertNull(cache.get(29));
    }

    @Test
    void singleFramesHaveALimitToo() {
        MemoryCache<Integer, String> cache = new MemoryCache<>(LIMIT);
        cache.nextFrame();
        for (int i = 0; i < 1000; i++) {
            cache.put(i, "Value", 10000);
            assertTrue(cache.getSize() <= (LIMIT * 4));
        }
        assertNotNull(cache.get(999));
        assertNull(cache.get(0));
    }

}
