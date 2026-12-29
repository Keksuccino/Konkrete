package de.keksuccino.persephone.media.subtitle.ass.script;

/**
 * The colors of old scripts got made for renderers that drew them directly into videos, always with the conversion of BT.601 from RGB to YUV, no matter which one the video uses. That's why their colors have to go the same way to fit
 * to the colors of the video: with the matrix of the script to YUV, and with the one of the video back to RGB.
 */
public enum ColorMatrix {

    /** The script doesn't tell it. It counts as {@link #BT601_LIMITED}. */
    DEFAULT,
    /** The script has a value that nobody knows. The colors should stay like they are. */
    UNKNOWN,
    /** The colors have to stay like they are. */
    NONE,
    BT601_LIMITED,
    BT601_FULL,
    BT709_LIMITED,
    BT709_FULL,
    SMPTE240M_LIMITED,
    SMPTE240M_FULL,
    FCC_LIMITED,
    FCC_FULL

}
