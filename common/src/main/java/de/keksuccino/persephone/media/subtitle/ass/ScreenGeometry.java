package de.keksuccino.persephone.media.subtitle.ass;

import de.keksuccino.persephone.media.subtitle.SubtitleCanvas;
import de.keksuccino.persephone.media.subtitle.ass.script.AssScript;
import org.jetbrains.annotations.NotNull;

/**
 * Turns the coordinates and sizes of a script into pixels of the screen, for one script size and one canvas.<br><br>
 *
 * A script has its own coordinate system ({@code PlayResX} and {@code PlayResY}) that covers the video. Two different things can stretch it:
 * <ul>
 *     <li><b>The script has another aspect ratio than its video.</b> Then positions and drawings get stretched, because the horizontal and the vertical {@link EventScale} are different. Text keeps
 *     its shape, because its size only depends on the vertical one.</li>
 *     <li><b>The pixels of the video aren't squares</b>, like on many DVDs. Then text also gets stretched together with the video. For that, everything horizontal first gets calculated without it,
 *     and the finished text gets stretched by {@link #aspect}.</li>
 * </ul>
 *
 * There are two kinds of events: placed ones, which have to fit to something in the video, and normal dialogue. Dialogue can use the bars around the video, and it stays completely visible when parts
 * of the video are cut off.
 */
final class ScreenGeometry {

    final int width;
    final int height;
    /** The rectangle of the complete video. It can be larger than the screen. */
    final int videoX;
    final int videoY;
    final int videoWidth;
    final int videoHeight;
    /** If dialogue gets placed on the screen instead of the video. */
    final boolean useBars;
    /** The size of the video for dialogue that uses the screen: the largest one with its aspect ratio that fits completely. */
    private final double fittingWidth;
    private final double fittingHeight;
    final int scriptWidth;
    final int scriptHeight;
    /**
     * The size of the video that the author worked with. The strength of blurs, the distance of the camera for 3D rotations and the speed of moving text depend on it, and also borders and shadows if the script wants that.
     */
    final double layoutWidth;
    final double layoutHeight;
    /**
     * How much wider than high the pixels of the video are on the screen. 1 for normal videos, and also if neither the script nor the file of the video tells its size in pixels. The finished text
     * gets stretched by it. The aspect ratio of the script has no influence on it.
     */
    final double aspect;
    private final EventScale placedScale;
    private final EventScale dialogueScale;

    /**
     * @param useBars If dialogue gets placed on the screen instead of the video.
     */
    ScreenGeometry(@NotNull SubtitleCanvas canvas, @NotNull AssScript script, boolean useBars) {
        this.width = canvas.width();
        this.height = canvas.height();
        this.videoX = canvas.videoX();
        this.videoY = canvas.videoY();
        this.videoWidth = canvas.videoWidth();
        this.videoHeight = canvas.videoHeight();
        this.useBars = useBars;
        this.scriptWidth = script.getWidth();
        this.scriptHeight = script.getHeight();
        // Compares the aspect ratios of video and screen without rounding
        long videoAspect = (long) this.videoWidth * this.height;
        long screenAspect = (long) this.videoHeight * this.width;
        this.fittingWidth = (videoAspect >= screenAspect) ? this.width : ((double) this.videoWidth * this.height) / this.videoHeight;
        this.fittingHeight = (videoAspect <= screenAspect) ? this.height : ((double) this.videoHeight * this.width) / this.videoWidth;
        // The script knows it best. Then the size of the video in its file counts, and if that's unknown too, the size of the script.
        boolean layoutKnown = (script.getLayoutWidth() > 0) && (script.getLayoutHeight() > 0);
        boolean storageKnown = (canvas.storageWidth() > 0) && (canvas.storageHeight() > 0);
        if (layoutKnown) {
            this.layoutWidth = script.getLayoutWidth();
            this.layoutHeight = script.getLayoutHeight();
        } else {
            this.layoutWidth = storageKnown ? canvas.storageWidth() : this.scriptWidth;
            this.layoutHeight = storageKnown ? canvas.storageHeight() : this.scriptHeight;
        }
        this.aspect = (layoutKnown || storageKnown) ? ((double) this.videoWidth / this.videoHeight) / (this.layoutWidth / this.layoutHeight) : 1.0;
        this.placedScale = this.createScale(this.videoWidth, this.videoHeight, script);
        this.dialogueScale = useBars ? this.createScale(this.fittingWidth, this.fittingHeight, script) : this.placedScale;
    }

    /**
     * If there is anything to draw on.
     */
    static boolean isUsable(@NotNull SubtitleCanvas canvas) {
        return (canvas.width() > 0) && (canvas.height() > 0) && (canvas.videoWidth() > 0) && (canvas.videoHeight() > 0);
    }

    /**
     * Horizontal position in the video, before the text gets stretched by {@link #aspect}.
     */
    double x(double x) {
        return ((x * this.videoWidth) / this.aspect / this.scriptWidth) + this.videoX;
    }

    /**
     * Horizontal position in the video on the screen.
     */
    double screenX(double x) {
        return ((x * this.videoWidth) / this.scriptWidth) + this.videoX;
    }

    /**
     * Vertical position in the video.
     */
    double y(double y) {
        return ((y * this.videoHeight) / this.scriptHeight) + this.videoY;
    }

    /**
     * Turns a position of the finished layout into one on the screen.
     */
    double stretch(double x) {
        return ((x - this.videoX) * this.aspect) + this.videoX;
    }

    /**
     * Position of a left margin.
     */
    double left(double x, boolean placed) {
        if (placed || !this.useBars) return this.x(x);
        return (x * this.fittingWidth) / this.aspect / this.scriptWidth;
    }

    /**
     * Position of a right margin, measured from the left side.
     */
    double right(double x, boolean placed) {
        if (placed || !this.useBars) return this.x(x);
        return ((x * this.fittingWidth) / this.aspect / this.scriptWidth) + (this.width - this.fittingWidth);
    }

    /**
     * Vertical position of text at the top.
     */
    double top(double y, boolean placed) {
        if (placed || !this.useBars) return this.y(y);
        return (y * this.fittingHeight) / this.scriptHeight;
    }

    /**
     * Vertical position of text in the middle.
     */
    double middle(double y, boolean placed) {
        if (placed || !this.useBars) return this.y(y);
        return ((y * this.fittingHeight) / this.scriptHeight) + ((this.height - this.fittingHeight) * 0.5);
    }

    /**
     * Vertical position of text at the bottom.
     */
    double bottom(double y, boolean placed) {
        if (placed || !this.useBars) return this.y(y);
        return ((y * this.fittingHeight) / this.scriptHeight) + (this.height - this.fittingHeight);
    }

    @NotNull
    EventScale getScale(boolean placed) {
        return placed ? this.placedScale : this.dialogueScale;
    }

    @NotNull
    private EventScale createScale(double contentWidth, double contentHeight, @NotNull AssScript script) {
        double x = contentWidth / this.scriptWidth;
        double y = contentHeight / this.scriptHeight;
        double layoutX = contentWidth / this.layoutWidth;
        double layoutY = contentHeight / this.layoutHeight;
        double borderX = script.isBorderScaled() ? x : layoutX;
        double borderY = script.isBorderScaled() ? y : layoutY;
        // Plain text has a fixed script size that nearly never has the aspect ratio of the video. Borders would be thicker at the sides than at the top.
        boolean plain = script.isPlainText();
        return new EventScale(x, y, plain ? y : x, plain ? borderY : borderX, borderY, layoutX, layoutY);
    }

}
