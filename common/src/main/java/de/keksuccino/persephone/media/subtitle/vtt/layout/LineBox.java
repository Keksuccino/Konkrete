package de.keksuccino.persephone.media.subtitle.vtt.layout;

/**
 * A line of a cue. All values are whole pixels.<br><br>
 *
 * The layout happens as if all text were horizontal. For vertical text, {@link CueBox} turns the finished lines by 90 degrees clockwise, so their top edge becomes the right one.
 *
 * @param number 0 for the first line of the cue.
 * @param top Distance to the start of the first line. Lines follow each other without gaps.
 * @param baseline Distance of the baseline to the top edge of the line. In vertical text, it's the middle of the line instead.
 */
public record LineBox(int number, int top, int height, int baseline) {
}
