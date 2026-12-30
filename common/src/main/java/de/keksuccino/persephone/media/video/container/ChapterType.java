package de.keksuccino.persephone.media.video.container;

/**
 * What a {@link Chapter} is about. That's good for a button that skips the credits, for example. Only MKV files can tell it, and only few of them do. All other chapters are {@link #CONTENT}, also if
 * they really contain credits.
 */
public enum ChapterType {

    /** The normal case: the chapter is a part of the video itself, or the file doesn't tell more about it. */
    CONTENT,
    /** The credits at the beginning, like the opening of a series. */
    OPENING_CREDITS,
    /** The credits at the end. */
    END_CREDITS,
    /** What happened in the episodes before. */
    RECAP,
    /** What happens in the next episode. */
    NEXT_PREVIEW,
    /** What happens in this episode, shown before it really starts. */
    PREVIEW,
    ADVERTISEMENT,
    /** A break between two parts. */
    INTERMISSION

}
