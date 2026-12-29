package de.keksuccino.persephone.media.subtitle;

import org.jetbrains.annotations.NotNull;

/**
 * The supported formats for subtitles.
 */
public enum SubtitleFormat {

    /** SubRip: plain text with simple formatting. */
    SRT("SRT"),
    /** Advanced SubStation Alpha and its older version SSA: text with styles, positions, animations and drawings. */
    ASS("ASS"),
    /** Presentation Graphic Stream: the images of Blu-ray discs. */
    PGS("PGS");

    @NotNull
    private final String displayName;

    SubtitleFormat(@NotNull String displayName) {
        this.displayName = displayName;
    }

    /**
     * The name like people know it.
     */
    @NotNull
    public String getDisplayName() {
        return this.displayName;
    }

}
