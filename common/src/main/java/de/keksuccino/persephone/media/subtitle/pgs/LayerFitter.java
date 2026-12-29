package de.keksuccino.persephone.media.subtitle.pgs;

import de.keksuccino.persephone.media.subtitle.SubtitleCanvas;
import org.jetbrains.annotations.NotNull;
import java.util.List;

/**
 * Keeps subtitles visible if the canvas cuts off parts of their frame. That's normal for videos without their black bars, because subtitles often are inside of the bars, and for videos that fill a screen with another shape.<br><br>
 *
 * Text that would be cut off moves inside by as much as the frame is cut off at that edge. So it has the same distance to the edge of the canvas as it had to the edge of the frame, and lines that belong together keep their distance.
 * Everything else stays where it is, because signs have to fit to the video.
 */
final class LayerFitter {

    /** Text that is closer to the edge than this part of the canvas counts as cut off. */
    private static final double MARGIN = 0.01;
    /** Text that is too large for the canvas gets smaller until it fills this part of it. */
    private static final double MAX_SIZE = 0.96;
    /** Images that are nearly as large as the frame are backgrounds. They get cut off like the video. */
    private static final double BACKGROUND_SIZE = 0.98;

    private LayerFitter() {
    }

    /**
     * Moves layers if that's necessary.
     *
     * @param layers Gets changed.
     * @return The geometry to draw them with. It's smaller than the original one if something is too large for the canvas.
     */
    @NotNull
    static FrameGeometry fit(@NotNull List<Layer> layers, @NotNull FrameGeometry geometry, @NotNull SubtitleCanvas canvas) {
        if (geometry.x() >= 0 && geometry.y() >= 0 && geometry.right() <= canvas.width() && geometry.bottom() <= canvas.height()) return geometry;
        double factor = 1.0;
        for (Layer layer : layers) {
            factor = Math.min(factor, getFactor(layer.width(), geometry.scaleX(), geometry.frameWidth(), canvas.width()));
            factor = Math.min(factor, getFactor(layer.height(), geometry.scaleY(), geometry.frameHeight(), canvas.height()));
        }
        FrameGeometry result = (factor < 1.0) ? geometry.shrink(factor, canvas) : geometry;
        int[] startsX = new int[layers.size()];
        int[] endsX = new int[layers.size()];
        int[] startsY = new int[layers.size()];
        int[] endsY = new int[layers.size()];
        for (int i = 0; i < layers.size(); i++) {
            Layer layer = layers.get(i);
            startsX[i] = layer.x();
            endsX[i] = layer.right();
            startsY[i] = layer.y();
            endsY[i] = layer.bottom();
        }
        int[] movesX = getMoves(startsX, endsX, result.x(), result.scaleX(), result.frameWidth(), canvas.width());
        int[] movesY = getMoves(startsY, endsY, result.y(), result.scaleY(), result.frameHeight(), canvas.height());
        for (int i = 0; i < layers.size(); i++) {
            if (movesX[i] != 0 || movesY[i] != 0) layers.set(i, layers.get(i).move(movesX[i], movesY[i]));
        }
        return result;
    }

    private static double getFactor(int size, double scale, int frameSize, int canvasSize) {
        return (size * scale > canvasSize && !isBackground(size, frameSize)) ? canvasSize * MAX_SIZE / (size * scale) : 1.0;
    }

    private static boolean isBackground(int size, int frameSize) {
        return size >= frameSize * BACKGROUND_SIZE;
    }

    /**
     * Calculates for one direction how far every layer has to move, in pixels of the frame. All layers in the first half of the frame move together, and all in the second half.
     *
     * @param starts Where the layers start in the frame.
     * @param offset Where the frame starts on the canvas.
     */
    private static int[] getMoves(int[] starts, int[] ends, int offset, double scale, int frameSize, int canvasSize) {
        // The edges of both halves on the canvas
        double firstStart = Double.MAX_VALUE;
        double firstEnd = -Double.MAX_VALUE;
        double secondStart = Double.MAX_VALUE;
        double secondEnd = -Double.MAX_VALUE;
        for (int i = 0; i < starts.length; i++) {
            if (isBackground(ends[i] - starts[i], frameSize)) continue;
            double start = offset + starts[i] * scale;
            double end = offset + ends[i] * scale;
            if (starts[i] + ends[i] <= frameSize) {
                firstStart = Math.min(firstStart, start);
                firstEnd = Math.max(firstEnd, end);
            } else {
                secondStart = Math.min(secondStart, start);
                secondEnd = Math.max(secondEnd, end);
            }
        }
        // They never move so far that they would be cut off at the other side
        double margin = canvasSize * MARGIN;
        double cutAtStart = -offset;
        double cutAtEnd = offset + frameSize * scale - canvasSize;
        double firstMove = (firstStart < margin) ? Math.max(0.0, Math.min(cutAtStart, canvasSize - margin - firstEnd)) : 0.0;
        double secondMove = (secondEnd > canvasSize - margin) ? Math.max(0.0, Math.min(cutAtEnd, secondStart - margin)) : 0.0;
        int[] moves = new int[starts.length];
        for (int i = 0; i < moves.length; i++) {
            if (!isBackground(ends[i] - starts[i], frameSize)) moves[i] = (int) Math.round(((starts[i] + ends[i] <= frameSize) ? firstMove : -secondMove) / scale);
        }
        return moves;
    }

}
