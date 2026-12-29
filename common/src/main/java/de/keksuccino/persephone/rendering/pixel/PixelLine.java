package de.keksuccino.persephone.rendering.pixel;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jetbrains.annotations.NotNull;

/**
 * Lines that are exactly one pixel thick and consist of whole pixels, so they are always sharp and fit to other pixel art.
 */
public final class PixelLine {

    private PixelLine() {
    }

    /**
     * Draws a line from one pixel to another one, including both. Good for a few lines per frame. Many lines belong into a {@link PixelCanvas}.
     */
    public static void draw(@NotNull GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1, int argb) {
        if ((argb >>> 24) == 0) return;
        split(x0, y0, x1, y1, (x, y, width, height) -> graphics.fill(x, y, x + width, y + height, argb));
    }

    /**
     * Splits the line into straight parts, which are as long as possible, so drawing it needs as few rectangles as possible.
     */
    public static void split(int x0, int y0, int x1, int y1, @NotNull PartConsumer consumer) {
        int distanceX = Math.abs(x1 - x0);
        int distanceY = Math.abs(y1 - y0);
        int stepX = (x0 < x1) ? 1 : -1;
        int stepY = (y0 < y1) ? 1 : -1;
        boolean flat = distanceX >= distanceY;
        int error = distanceX - distanceY;
        int x = x0;
        int y = y0;
        int partX = x0;
        int partY = y0;
        while ((x != x1) || (y != y1)) {
            int nextX = x;
            int nextY = y;
            int doubledError = error * 2;
            if (doubledError >= -distanceY) {
                error -= distanceY;
                nextX += stepX;
            }
            if (doubledError <= distanceX) {
                error += distanceX;
                nextY += stepY;
            }
            if (flat ? (nextY != y) : (nextX != x)) {
                acceptPart(partX, partY, x, y, consumer);
                partX = nextX;
                partY = nextY;
            }
            x = nextX;
            y = nextY;
        }
        acceptPart(partX, partY, x, y, consumer);
    }

    private static void acceptPart(int x0, int y0, int x1, int y1, @NotNull PartConsumer consumer) {
        consumer.accept(Math.min(x0, x1), Math.min(y0, y1), Math.abs(x1 - x0) + 1, Math.abs(y1 - y0) + 1);
    }

    @FunctionalInterface
    public interface PartConsumer {

        /**
         * One of the sizes is always 1.
         */
        void accept(int x, int y, int width, int height);

    }

}
