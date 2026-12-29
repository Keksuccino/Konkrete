package de.keksuccino.persephone.media.image.animated;

import org.jetbrains.annotations.NotNull;

/**
 * One frame of an animated image: the region of the canvas it covers, how long it stays visible and how it gets composed onto the canvas.<br>
 * The region is always inside of the canvas. If a format allows frames to reach past the canvas, like GIF, they get cut off. A region can also be empty (no width or height),
 * then the frame only keeps showing the canvas for its delay.
 */
public interface AnimatedImageFrame {

    int x();

    int y();

    int width();

    int height();

    /**
     * How long the frame should stay visible, in nanoseconds. Can be 0 for APNG images and for images without an animation. So code that plays the frames by itself should show each of them for at
     * least {@link AnimatedFrameStream#MIN_FRAME_DELAY_NANOS}, like {@link AnimatedFrameStream} does.
     */
    long delayNanos();

    /**
     * What happens to the region before the next frame gets composed.
     */
    @NotNull
    Disposal disposal();

    /**
     * How the pixels of the frame get drawn over the ones that are in its region already.
     */
    @NotNull
    Blending blending();

    enum Disposal {

        /** The frame stays on the canvas. */
        KEEP,
        /** The region gets fully transparent. */
        CLEAR,
        /** The region shows again what it showed before this frame. */
        RESTORE

    }

    enum Blending {

        /** The frame replaces all pixels of its region, also with transparent ones. */
        REPLACE,
        /** Transparent and translucent pixels of the frame let the old ones shine through. */
        OVER

    }

}
