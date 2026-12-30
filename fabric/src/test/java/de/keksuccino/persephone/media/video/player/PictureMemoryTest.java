package de.keksuccino.persephone.media.video.player;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PictureMemoryTest {

    private static final long FRAME = 1000L;

    @Test
    void theDecoderCountsToo() {
        for (int pictures = PictureMemory.MIN_PICTURES; pictures <= PictureMemory.MAX_PICTURES; pictures++) {
            assertEquals(pictures, new PictureMemory((PictureMemory.DECODER_FRAMES + pictures) * FRAME).reserve(FRAME));
        }
    }

    @Test
    void thereAreAlwaysEnoughPicturesButNeverTooMany() {
        assertEquals(PictureMemory.MIN_PICTURES, new PictureMemory(0L).reserve(FRAME));
        assertEquals(PictureMemory.MIN_PICTURES, new PictureMemory(1000L).reserve(1L << 40));
        assertEquals(PictureMemory.MAX_PICTURES, new PictureMemory(1L << 40).reserve(FRAME));
        assertEquals(PictureMemory.MAX_PICTURES, new PictureMemory(1L << 40).reserve(0L));
    }

    @Test
    void videosShareTheMemory() {
        PictureMemory memory = new PictureMemory(40L * FRAME);
        assertEquals(12, memory.reserve(FRAME));
        assertEquals(12, memory.reserve(FRAME));
        // There is nothing left, so this one gets more than its share
        assertEquals(PictureMemory.MIN_PICTURES, memory.reserve(FRAME));
        assertEquals(PictureMemory.MIN_PICTURES, memory.reserve(FRAME));
        memory.free(FRAME, 6);
        memory.free(FRAME, 6);
        memory.free(FRAME, 12);
        assertEquals(12, memory.reserve(FRAME));
    }

    @Test
    void theMemoryOfAnEndedVideoGoesToTheOthers() {
        PictureMemory memory = new PictureMemory(40L * FRAME);
        assertEquals(12, memory.reserve(FRAME));
        assertEquals(12, memory.reserve(FRAME));
        assertEquals(4, memory.reserve(FRAME));
        // There is too much in use already, but nobody loses something
        assertEquals(4, memory.reserveMore(FRAME, 4));
        assertEquals(12, memory.reserveMore(FRAME, 12));
        memory.free(FRAME, 12);
        assertEquals(12, memory.reserveMore(FRAME, 4));
        assertEquals(12, memory.reserveMore(FRAME, 12));
        // Exactly the whole memory is in use
        memory.free(FRAME, 12);
        assertEquals(12, memory.reserve(FRAME));
    }

}
