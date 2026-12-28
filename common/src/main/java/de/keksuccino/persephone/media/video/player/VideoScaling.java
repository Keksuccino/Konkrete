package de.keksuccino.persephone.media.video.player;

/**
 * How a video fits into an area with other proportions.
 */
public enum VideoScaling {

    /** Fills the whole area and distorts the video for that. */
    STRETCH,
    /** Shows the whole video as large as possible in the center. What is left of the area stays empty. */
    FIT,
    /** Fills the whole area and cuts off what doesn't fit, equally on both sides. */
    COVER

}
