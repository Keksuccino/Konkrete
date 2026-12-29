package de.keksuccino.persephone.media.subtitle.raster;

import org.junit.jupiter.api.Test;
import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlurTest {

    private final Blur blur = new Blur();

    private static Mask rectangle(int x, int y, int width, int height) {
        Mask mask = new Mask();
        mask.reset(x, y, width, height);
        for (int row = 0; row < height; row++) Arrays.fill(mask.data, row * mask.stride, (row * mask.stride) + width, (byte) 255);
        return mask;
    }

    /**
     * How much of a blurred line from 0 to a length is left at the center of a pixel. This is the integral of the gaussian function, with 16 steps per pixel.
     */
    private static double blurredLine(int position, int length, double deviation) {
        if (deviation == 0.0) return ((position >= 0) && (position < length)) ? 1.0 : 0.0;
        double sum = 0.0;
        for (int i = 0; i < (length * 16); i++) {
            double distance = (((i + 0.5) / 16.0) - position - 0.5) / deviation;
            sum += Math.exp(-0.5 * distance * distance);
        }
        return sum / (16.0 * deviation * Math.sqrt(2.0 * Math.PI));
    }

    @Test
    void gaussianHasTheRightStrength() {
        // The first ones use the image in its original size, the others with a half, a quarter, and so on
        for (double deviation : new double[] {1.5, 2.5, 4.0, 9.0, 20.0, 45.0}) {
            for (double ratio : new double[] {1.0, 0.0, 0.6}) {
                Mask mask = rectangle(10, 20, 61, 30);
                this.blur.gaussian(mask, deviation, deviation * ratio);
                double[] columns = new double[320];
                for (int x = 0; x < columns.length; x++) columns[x] = blurredLine(x - 130, 61, deviation);
                for (int y = -80; y < 150; y += 7) {
                    double row = 255.0 * blurredLine(y - 20, 30, deviation * ratio);
                    for (int x = 0; x < columns.length; x++) assertEquals(row * columns[x], mask.get(x - 120, y), 3.0);
                }
            }
        }
    }

    @Test
    void gaussianKeepsTheEnergyAndTheSymmetry() {
        Random random = new Random(5);
        for (int i = 0; i < 60; i++) {
            int width = 1 + random.nextInt(50);
            int height = 1 + random.nextInt(50);
            double deviation = 0.3 + (random.nextDouble() * 12.0);
            Mask mask = rectangle(0, 0, width, height);
            this.blur.gaussian(mask, deviation, deviation);
            double sum = 0.0;
            for (int y = 0; y < mask.getHeight(); y++) {
                for (int x = 0; x < mask.getWidth(); x++) {
                    int value = mask.get(mask.getX() + x, mask.getY() + y);
                    sum += value;
                    assertEquals(value, mask.get(width - 1 - mask.getX() - x, height - 1 - mask.getY() - y), 2);
                }
            }
            // Small shapes lose a bit, because most of their pixels get so faint that they become 0
            assertEquals(255.0 * width * height, sum, (0.02 * 255.0 * width * height) + (0.6 * mask.getWidth() * mask.getHeight()));
        }
    }

    @Test
    void nothingOutsideOfThePaddingHasAnInfluence() {
        for (double deviation : new double[] {0.5, 1.7, 5.0, 30.0}) {
            Mask mask = rectangle(0, 0, 40, 40);
            this.blur.gaussian(mask, deviation, deviation);
            int padding = Blur.getPadding(deviation);
            assertTrue((mask.getX() >= -padding) && (mask.getY() >= -padding));
            assertEquals(0, mask.get(-padding - 1, 20));
        }
        assertEquals(0, Blur.getPadding(0.0));
    }

    @Test
    void boxKeepsTheFaintPixelsAtTheEdge() {
        // For every number of steps, how far away from the edge something is still visible
        for (int[] expected : new int[][] {{1, 1}, {3, 3}, {4, 4}, {7, 4}, {8, 5}, {20, 5}}) {
            Mask mask = rectangle(0, 0, 40, 40);
            this.blur.box(mask, expected[0]);
            assertTrue(mask.get(-expected[1], 20) > 0);
        }
    }

    /**
     * Compares the blur of random pixels with a simple version that doesn't round anything.
     */
    @Test
    void boxIsTheAverageOfTheNeighbors() {
        Random random = new Random(9);
        int size = 60;
        for (int times = 1; times <= 6; times++) {
            for (int i = 0; i < 20; i++) {
                Mask mask = MaskOperationsTest.randomMask(random, -5, 3, 1 + random.nextInt(30), 1 + random.nextInt(12));
                double[][] pixels = new double[size][size];
                for (int y = 0; y < size; y++) {
                    for (int x = 0; x < size; x++) pixels[y][x] = mask.get(x - 15, y - 15);
                }
                for (int step = 0; step < times; step++) {
                    double[][] next = new double[size][size];
                    for (int y = 1; y < (size - 1); y++) {
                        for (int x = 1; x < (size - 1); x++) {
                            for (int k = 0; k < 9; k++) next[y][x] += pixels[y - 1 + (k / 3)][x - 1 + (k % 3)] * (((k & 1) != 0) ? 2.0 : ((k == 4) ? 4.0 : 1.0)) / 16.0;
                        }
                    }
                    pixels = next;
                }
                this.blur.box(mask, times);
                // Every step rounds down, and all of them except for the last one have larger steps between their values
                double lost = (times == 1) ? 0.0 : times;
                double tolerance = (times == 1) ? 0.0 : (times + 3.0);
                for (int y = 0; y < size; y++) {
                    for (int x = 0; x < size; x++) assertEquals(Math.floor(pixels[y][x]) - lost, mask.get(x - 15, y - 15), tolerance);
                }
            }
        }
    }

}
