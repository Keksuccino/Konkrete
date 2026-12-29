package de.keksuccino.persephone.media.subtitle.ass;

import de.keksuccino.persephone.media.subtitle.ass.script.AssDrawing;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Characters between two blocks of tags, or a drawing, with the look they have at a certain time.
 */
final class TextRun {

    /** The characters of the line that belong to it. */
    int start;
    int end;
    /** Null for text. A drawing has exactly one character. */
    @Nullable
    AssDrawing drawing;
    final TextStyle style = new TextStyle();
    /** Additional alpha from {@code \fad}. 0 is opaque. */
    int fade;
    /**
     * If it has to get drawn on its own. Otherwise it looks the same as the text before it, and they get drawn together, which also makes letters connect over the tags between them.
     */
    boolean startsSegment;
    /** The karaoke that starts here. */
    KaraokeType karaoke;
    /** Milliseconds between the end of the syllable before and the start of this one. */
    int karaokeDelay;
    int karaokeDuration;
    /** If the delay counts from the start of the event. */
    boolean karaokeRestarted;

    /**
     * Compares it with the run before it to find out if both can get drawn together.
     *
     * @param karaokeBefore The last kind of karaoke that was there.
     */
    boolean hasToStartSegment(@NotNull TextRun before, @NotNull KaraokeType karaokeBefore) {
        if ((this.karaokeDuration != 0) || ((this.karaoke != KaraokeType.NONE) && (this.karaoke != karaokeBefore))) return true;
        return (this.drawing != null) || (before.drawing != null) || !this.style.looksLike(before.style);
    }

}
