package de.keksuccino.persephone.media.subtitle.ass;

import de.keksuccino.persephone.media.subtitle.ass.script.AssShape;
import de.keksuccino.persephone.media.subtitle.ass.script.AssStyle;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

/**
 * Everything that the tags and the effect of an event say about it at a certain time. {@link TagInterpreter} fills it. Coordinates are units of the script. Gets reused.<br><br>
 *
 * The runs of the same event are always the same pieces of text, only their look changes.
 */
final class EventState {

    TextRun[] runs = {};
    int runCount;
    /** The style that was the current one at the end of the line. Its margins count. */
    AssStyle lastStyle;
    /** The look at the end of the line. It decides about the box behind all lines (border style 4). */
    final TextStyle lastLook = new TextStyle();
    /** The {@link TextRun#fade} at the end of the line. Only for the box behind all lines (border style 4). */
    int lastFade;
    /** 1 to 9 like the number pad. */
    int alignment;
    /** Number of the character set, from the style or {@code \fe}. Only {@link LineShaper#AUTOMATIC_DIRECTION} matters: the first letter decides about the direction of the text then. */
    int encoding;
    boolean avoidsCollisions;
    boolean hasPosition;
    double positionX;
    double positionY;
    boolean hasOrigin;
    double originX;
    double originY;
    /** If the script cuts the event off somewhere. Without that, the rectangle is the whole video. */
    boolean hasClip;
    /** The rectangle where the event is visible. If {@link #clipInverse} is true, it's the one where it isn't. */
    int clipLeft;
    int clipTop;
    int clipRight;
    int clipBottom;
    boolean clipInverse;
    /** The clip with a drawing, which counts together with the rectangle. Null if there is none. */
    @Nullable
    AssShape shapeClip;
    /** What the coordinates of {@link #shapeClip} have to get multiplied with, to get units of the script. */
    double shapeClipScale;
    boolean shapeClipInverse;
    /** How far the scrolling effect of the event has moved the text already. */
    double scrolled;
    /** The part of the way into the box of a marquee that is still missing, from 1 to 0. */
    double marqueeIn;
    /** The part of the way out of the box of a marquee that is done, from 0 to 1. */
    double marqueeOut;
    /**
     * The state is the same from here until {@link #validUntil}, which isn't included. In milliseconds of the video. If both are the same, something changes all the time.
     */
    long validFrom;
    long validUntil;

    /**
     * Adds a run, whose fields all have old values.
     */
    @NotNull
    TextRun addRun() {
        if (this.runCount == this.runs.length) {
            this.runs = Arrays.copyOf(this.runs, Math.max(4, this.runCount * 2));
            for (int i = this.runCount; i < this.runs.length; i++) this.runs[i] = new TextRun();
        }
        return this.runs[this.runCount++];
    }

    /**
     * Tells that something changes at a time, so the state only counts for the side where the current time is.
     */
    void changesAt(long change, long time) {
        if (time < change) {
            this.validUntil = Math.min(this.validUntil, change);
        } else {
            this.validFrom = Math.max(this.validFrom, change);
        }
    }

    /**
     * Tells that something is moving.
     */
    void changesAlways(long time) {
        this.validFrom = time;
        this.validUntil = time;
    }

    boolean isValidAt(long time) {
        return (time >= this.validFrom) && (time < this.validUntil);
    }

}
