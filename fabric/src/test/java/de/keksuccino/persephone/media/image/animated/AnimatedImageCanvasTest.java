package de.keksuccino.persephone.media.image.animated;

import de.keksuccino.persephone.media.image.apng.ApngImage;
import de.keksuccino.persephone.media.image.apng.ApngTestFiles;
import org.junit.jupiter.api.Test;
import java.io.IOException;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnimatedImageCanvasTest {

    @Test
    void drawsAllFramesAndCanRestart() throws IOException {
        byte[] file = ApngTestFiles.randomAnimation(new Random(3), 12, 9, 7);
        int[][] expected = ApngTestFiles.composeAll(file);
        ApngImage image = ApngTestFiles.read(file);

        try (AnimatedImageCanvas canvas = new AnimatedImageCanvas(image)) {
            assertThrows(IllegalStateException.class, canvas::getPixels);
            for (int play = 0; play < 2; play++) {
                for (int frame = 0; frame < expected.length; frame++) {
                    assertTrue(canvas.nextFrame());
                    assertArrayEquals(expected[frame], canvas.getPixels());
                    assertSame(image.getFrame(frame), canvas.getFrame());
                }
                assertFalse(canvas.nextFrame());
                assertArrayEquals(expected[expected.length - 1], canvas.getPixels());
                canvas.restart();
            }
            canvas.nextFrame();
            canvas.nextFrame();
            canvas.restart();
            canvas.nextFrame();
            assertArrayEquals(expected[0], canvas.getPixels());
        }
    }

    @Test
    void brokenFrameEndsThePlay() throws IOException {
        byte[] file = ApngTestFiles.png(4, 4, 8, ApngImage.COLOR_TYPE_RGBA).header().animationControl(3, 0)
                .frameControl(4, 4, 0, 0, 1, 10, 0, 0).imageData(ApngTestFiles.solid(4, 4, 255, 0, 0, 255))
                .frameControl(2, 2, 2, 2, 1, 10, 0, 0).fdAT(new byte[] {0x78, (byte) 0x9C, 1, 2, 3})
                .frame(1, 1, 0, 0, 1, 10, 0, 0, ApngTestFiles.solid(1, 1, 0, 0, 255, 255))
                .end();

        try (AnimatedImageCanvas canvas = new AnimatedImageCanvas(ApngTestFiles.read(file))) {
            assertTrue(canvas.nextFrame());
            assertThrows(IOException.class, canvas::nextFrame);
            assertThrows(IllegalStateException.class, canvas::getPixels);
            assertFalse(canvas.nextFrame());
            canvas.restart();
            assertTrue(canvas.nextFrame());
            assertEquals(AnimatedImageTestSupport.abgr(255, 0, 0, 255), canvas.getPixels()[15]);
        }
    }

}
