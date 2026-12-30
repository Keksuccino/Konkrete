package de.keksuccino.persephone.media.video.container;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.Locale;

/**
 * A part of a video that people can jump to, like a scene or the end credits. {@link Demuxer#getChapters()} lists the ones of a file, and
 * {@link de.keksuccino.persephone.media.video.player.VideoPlayer#getChapters()} the ones of a player.<br>
 * Mods can also give a video chapters of their own. {@link #of(double, String)} is all they need for that.<br><br>
 *
 * The chapters in a list always fit together, no matter how broken a file is:
 * <ul>
 *     <li>They are sorted by their start, and all of them start inside of the video.</li>
 *     <li>Two chapters either don't overlap at all, or one of them is completely inside of the other, like scenes inside of an act. The outer one comes first then, and the {@link #level()} of the inner
 *     one is higher. That's rare, nearly all files only have chapters with level 0.</li>
 *     <li>There can be time in front of the first chapter and between two chapters that belongs to none.</li>
 * </ul>
 *
 * @param number Position in the list of all chapters, starting with 1. 0 as long as the chapter isn't part of such a list.
 * @param level How many other chapters are around this one, normally 0.
 * @param startNanos When it starts in the video.
 * @param endNanos When it ends in the video. Most files don't tell it. Then it's where the next chapter starts, or the end of the video. {@link #UNKNOWN_END} if nobody knows how long the video is.
 * @param type What the chapter is about, normally {@link ChapterType#CONTENT}, because only few files tell it.
 * @param names The name in every language that the file has it in, in the order of the file. Empty if the chapter has no name. {@link #getName(Locale)} chooses one.
 */
public record Chapter(int number, int level, long startNanos, long endNanos, @NotNull ChapterType type, @NotNull List<Name> names) {

    /** Later than the end of every video. */
    public static final long UNKNOWN_END = Long.MAX_VALUE;
    private static final double NANOS_PER_SECOND = 1.0E9;

    public Chapter {
        names = List.copyOf(names);
    }

    /**
     * Creates a chapter for a video that has none, see {@link de.keksuccino.persephone.media.video.player.VideoPlayer#setChapters(List)}. It ends where the next one starts.
     */
    @NotNull
    public static Chapter of(double startSeconds, @NotNull String name) {
        return new Chapter(0, 0, Math.round(startSeconds * NANOS_PER_SECOND), UNKNOWN_END, ChapterType.CONTENT, List.of(new Name(name, null)));
    }

    /**
     * When it starts in the video, in seconds like all times of the player.
     */
    public double startSeconds() {
        return this.startNanos / NANOS_PER_SECOND;
    }

    /**
     * When it ends in the video, in seconds like all times of the player. Infinite for {@link #UNKNOWN_END}.
     */
    public double endSeconds() {
        return (this.endNanos == UNKNOWN_END) ? Double.POSITIVE_INFINITY : (this.endNanos / NANOS_PER_SECOND);
    }

    /**
     * Chooses the name that fits best to a language. If there is none in this language, it's the English one, or the first one if that's missing too.
     *
     * @return NULL if the chapter has no name at all. {@link de.keksuccino.persephone.media.video.player.ChapterNames} has something to show for these too.
     */
    @Nullable
    public String getName(@NotNull Locale locale) {
        Name best = null;
        int bestMatch = -1;
        for (Name name : this.names) {
            if (name.text().isBlank()) continue;
            // Every match in the right language counts more than an English name
            int match = 2 * LanguageTags.getMatch(name.language(), locale);
            if (match == 0 && LanguageTags.getMatch(name.language(), Locale.ENGLISH) > 0) match = 1;
            if (match > bestMatch) {
                best = name;
                bestMatch = match;
            }
        }
        return (best != null) ? best.text() : null;
    }

    /**
     * @param text Never empty in the chapters of a file.
     * @param language Language tag (BCP 47) like "de", "ja" or "pt-BR", made for {@link Locale#forLanguageTag(String)}. NULL if the file doesn't tell it. MKV and WebM files that don't tell it count as
     * "en" instead, because that's the default of the format.
     */
    public record Name(@NotNull String text, @Nullable String language) {
    }

}
