package de.keksuccino.persephone.media.subtitle.raster;

import org.junit.jupiter.api.Test;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MaskOperationsTest {

    private final Random random = new Random(7);

    /**
     * A mask with random pixels. Many of them are 0 or 255, because these values have shortcuts.
     */
    static Mask randomMask(Random random, int x, int y, int width, int height) {
        Mask mask = new Mask();
        mask.reset(x, y, width, height);
        int mode = 0;
        for (int row = 0; row < height; row++) {
            int changes = 8 << random.nextInt(4);
            for (int column = 0; column < width; column++) {
                if (random.nextInt(changes) == 0) mode = random.nextInt(3);
                mask.data[(row * mask.stride) + column] = (byte) ((mode == 0) ? 0 : ((mode == 1) ? 255 : random.nextInt(256)));
            }
        }
        return mask;
    }

    private Mask randomMask() {
        return randomMask(this.random, this.random.nextInt(40) - 20, this.random.nextInt(20) - 10, 1 + this.random.nextInt(40), 1 + this.random.nextInt(12));
    }

    private interface Operation {

        int apply(int target, int source);

    }

    private static void assertPixels(Mask before, Mask source, int offsetX, int offsetY, Mask after, Operation expected) {
        for (int y = before.getY(); y < (before.getY() + before.getHeight()); y++) {
            for (int x = before.getX(); x < (before.getX() + before.getWidth()); x++) {
                assertEquals(expected.apply(before.get(x, y), source.get(x - offsetX, y - offsetY)), after.get(x, y));
            }
        }
        for (int row = 0; row < after.height; row++) {
            for (int column = after.width; column < after.stride; column++) assertEquals(0, after.data[(row * after.stride) + column]);
        }
    }

    @Test
    void combinesEveryPixelWhereTheMasksOverlap() {
        Mask result = new Mask();
        for (int i = 0; i < 300; i++) {
            Mask target = this.randomMask();
            Mask source = this.randomMask();
            int offsetX = this.random.nextInt(21) - 10;
            int offsetY = this.random.nextInt(9) - 4;
            result.copyFrom(target);
            MaskOperations.add(result, source, offsetX, offsetY);
            assertPixels(target, source, offsetX, offsetY, result, (a, b) -> Math.min(255, a + b));
            result.copyFrom(target);
            MaskOperations.subtract(result, source);
            assertPixels(target, source, 0, 0, result, (a, b) -> (a > b) ? (a - (b / 2)) : 0);
        }
    }

    @Test
    void shiftMovesAPartOfEveryPixelToTheNextOne() {
        for (int i = 0; i < 100; i++) {
            Mask before = this.randomMask();
            Mask after = new Mask();
            after.copyFrom(before);
            // -80 is one and a quarter to the left, which is the same as two to the left and three quarters back
            MaskOperations.shift(after, -80, 16);
            for (int y = before.getY(); y <= (before.getY() + before.getHeight()); y++) {
                for (int x = before.getX() - 2; x < (before.getX() + before.getWidth()); x++) {
                    int above = shiftedColumn(before, x, y - 1);
                    int here = shiftedColumn(before, x, y);
                    assertEquals(here - (here >> 2) + (above >> 2), after.get(x, y));
                }
            }
        }
    }

    private static int shiftedColumn(Mask mask, int x, int y) {
        int moved = mask.get(x + 1, y);
        int here = mask.get(x + 2, y);
        return here - ((here * 48) >> 6) + ((moved * 48) >> 6);
    }

}
