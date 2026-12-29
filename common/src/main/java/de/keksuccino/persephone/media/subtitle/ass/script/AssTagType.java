package de.keksuccino.persephone.media.subtitle.ass.script;

/**
 * The override tags. Everything that isn't allowed for a tag is sorted out already, so these are the only possible values.<br><br>
 *
 * "No value" means {@link AssTag#hasValue()} is false. Most tags go back to the value of the current style then. The current style is the one of the event, or the one of the last {@link #RESET}.<br><br>
 *
 * Tags inside of an {@link #ANIMATION} have a progress from 0 to 1, all others have the progress 1. For "animated" tags, the new value is {@code old * (1 - progress) + value * progress}, where old is what the tags before
 * have left behind. Limits count for the result, not for the value of the tag. All other tags work the same inside and outside of animations. Without a value, the progress never matters.
 */
public enum AssTagType {

    /** {@code \bord}: width of the border in both directions. Animated, at least 0. No value: style. */
    BORDER,
    /** {@code \xbord}, like {@link #BORDER}. */
    BORDER_X,
    /** {@code \ybord}, like {@link #BORDER}. */
    BORDER_Y,
    /** {@code \shad}: distance of the shadow in both directions. Animated, at least 0. No value: style. */
    SHADOW,
    /** {@code \xshad}, like {@link #SHADOW}, but it can be negative. */
    SHADOW_X,
    /** {@code \yshad}, like {@link #SHADOW}, but it can be negative. */
    SHADOW_Y,
    /** {@code \blur}: strength of the Gaussian blur. Animated, from 0 to 100. No value: 0. */
    BLUR,
    /** {@code \be}: how often the edges get blurred. Animated, but the result is a whole number: 0.5 gets added, then the fraction is cut off, then it's limited to 0 to 127. No value: 0. */
    EDGE_BLUR,

    /** {@code \fn}: {@link AssTag#getFontName()}. Starts with an @ for vertical text. No value: style. */
    FONT_NAME,
    /** {@code \fs}: size of the font. Animated. No value: style, and also if the result isn't greater than 0. */
    FONT_SIZE,
    /** {@code \fs} with a sign. The new size is {@code old * (1 + progress * value / 10)}, or the one of the style if that isn't greater than 0. Always has a value. */
    FONT_SIZE_CHANGE,
    /** {@code \fscx}: horizontal scale as a factor, 1 is the normal size. Animated, at least 0. No value: style. */
    SCALE_X,
    /** {@code \fscy}, like {@link #SCALE_X}. */
    SCALE_Y,
    /** {@code \fsp}: additional space between characters. Animated, can be negative. No value: style. */
    SPACING,
    /** {@code \b}: weight of the font, at least 100. 400 is normal, 700 is bold. No value: style. */
    WEIGHT,
    /** {@code \i}: 0 or 1. No value: style. */
    ITALIC,
    /** The tag {@code u}: 0 or 1. No value: style. */
    UNDERLINE,
    /** {@code \s}: 0 or 1. No value: style. */
    STRIKEOUT,
    /** {@code \fe}: number of the character set, see {@link AssStyle#encoding()}. No value: style. */
    ENCODING,

    /** {@code \frx}: rotation around the X axis in degrees. Animated. No value: 0. */
    ROTATION_X,
    /** {@code \fry}: rotation around the Y axis in degrees. Animated. No value: 0. */
    ROTATION_Y,
    /** {@code \frz} and {@code \fr}: rotation around the Z axis in degrees, counterclockwise. Animated. No value: style. */
    ROTATION_Z,
    /** {@code \fax}: horizontal shearing. Animated. No value: 0. */
    SHEAR_X,
    /** {@code \fay}: vertical shearing. Animated. No value: 0. */
    SHEAR_Y,

    /** {@code \c} and {@code \1c}: 0xBBGGRR. The alpha doesn't change. Every channel is animated on its own, the fraction of the result gets cut off. No value: style. */
    PRIMARY_COLOR,
    /** {@code \2c}, like {@link #PRIMARY_COLOR}. */
    SECONDARY_COLOR,
    /** {@code \3c}, like {@link #PRIMARY_COLOR}. */
    BORDER_COLOR,
    /** {@code \4c}, like {@link #PRIMARY_COLOR}. */
    SHADOW_COLOR,
    /**
     * {@code \1a}: 0 is opaque, 255 is invisible. Animated, the fraction of the result gets cut off. The value can be up to 0xFFFFFFFF for broken tags. The animation uses all of it, and the lowest 8 bits of the result are the
     * alpha. Results above 0x7FFFFFFF give 0. No value: style.
     */
    PRIMARY_ALPHA,
    /** {@code \2a}, like {@link #PRIMARY_ALPHA}. */
    SECONDARY_ALPHA,
    /** {@code \3a}, like {@link #PRIMARY_ALPHA}. */
    BORDER_ALPHA,
    /** {@code \4a}, like {@link #PRIMARY_ALPHA}. */
    SHADOW_ALPHA,
    /** {@code \alpha}: all four alphas at once, like {@link #PRIMARY_ALPHA}. */
    ALPHA,

    /** {@code \an} and {@code \a}: 1 to 9 like the number pad. Counts for the whole line, so only the first one exists. No value: style, the one that is the current one at this tag. */
    ALIGNMENT,
    /** {@code \pos}: X and Y. Counts for the whole line, so only the first one of this and {@link #MOVEMENT} exists. Turns off the avoiding of collisions. */
    POSITION,
    /**
     * {@code \move}: X and Y of the start, X and Y of the end, and the times of the start and the end in milliseconds since the start of the event. The first time is never the larger one. If none of the times is greater than 0, the
     * movement lasts as long as the event. Otherwise like {@link #POSITION}.
     */
    MOVEMENT,
    /** {@code \org}: X and Y of the center of all rotations. Counts for the whole line, so only the first one exists. Turns off the avoiding of collisions. */
    ORIGIN,
    /**
     * {@code \fade} and {@code \fad}: three alphas and four times in milliseconds since the start of the event. The alpha is the first one until time 1, changes to the second one until time 2, stays until time 3, and changes to the
     * third one until time 4. If time 1 and time 4 are both -1, time 1 is 0, time 4 is the duration of the event, and time 3 is how long before the end the last change starts. Only the first one exists. Only counts for the text and
     * drawings after it.
     */
    FADE,
    /** {@code \clip}: left, top, right and bottom of the visible rectangle. Whole numbers. Animated, the fraction of the result gets cut off. The last one of this and {@link #INVERSE_CLIP} counts for the whole line. */
    CLIP,
    /** {@code \iclip}: the rectangle that isn't visible. Continues with the rectangle of a {@link #CLIP} before it, and the other way around. */
    INVERSE_CLIP,
    /**
     * {@code \clip} with a drawing: {@link AssTag#getShape()}, and the value is the same as {@link AssDrawing#scale()}. Counts for the whole line, so only the first one of this and {@link #INVERSE_SHAPE_CLIP} exists. A
     * rectangle counts at the same time.
     */
    SHAPE_CLIP,
    /** {@code \iclip} with a drawing: the shape is what isn't visible. */
    INVERSE_SHAPE_CLIP,

    /**
     * {@code \k}: the text up to the next karaoke tag is a syllable. It has the secondary color, and switches to the primary one at once when its time comes. The value is how long the syllable lasts
     * in milliseconds, so when the time of the next one comes. It can have a fraction and be larger than an int.<br><br>
     *
     * All karaoke tags only leave something behind for the next character or drawing: the kind, a delay and a duration. This one adds the duration that is there to the delay, and sets the kind and
     * the duration.
     */
    KARAOKE,
    /** {@code \kf} and {@code \K}: the primary color fills the syllable from left to right as long as it lasts. Otherwise like {@link #KARAOKE}. */
    KARAOKE_FILL,
    /** {@code \ko}: the syllable also has no border until its time comes. Otherwise like {@link #KARAOKE}. */
    KARAOKE_BORDER,
    /** {@code \kt}: the next karaoke starts at this time in milliseconds since the start of the event. Sets the delay, removes the duration, and the end of the karaoke before doesn't matter anymore. */
    KARAOKE_START,

    /**
     * {@code \t}: {@link AssTag#getTags()} are the tags that get animated, never another animation. Values: start and end in milliseconds since the start of the event, and the acceleration. An end of 0 is the end of the event. The
     * progress is 0 before the start, 1 at the end and after it, and {@code ((time - start) / (end - start)) ^ acceleration} between them. Turns off the avoiding of collisions, also without any tags.
     */
    ANIMATION,
    /** {@code \r}: everything goes back to {@link AssTag#getStyle()}, or to the style of the event without a value. The alignment, position, origin, clips, fade and karaoke stay. */
    RESET

}
