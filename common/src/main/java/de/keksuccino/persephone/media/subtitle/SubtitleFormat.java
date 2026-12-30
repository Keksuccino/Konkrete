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
    PGS("PGS"),
    /** Web Video Text Tracks: the subtitles of web browsers, with places, regions and style sheets. */
    WEBVTT("WebVTT"),
    /** 3GPP Timed Text, the text format of MP4 files, and the older text format of QuickTime files: text with styles and positions, and sometimes karaoke or scrolling. */
    TX3G("Timed Text");

    @NotNull
    private final String displayName;

    SubtitleFormat(@NotNull String displayName) {
        this.displayName = displayName;
    }

    /**
     * If the subtitles are text that needs fonts, so the ones that come with a video matter for them. Otherwise, they are images.
     */
    public boolean isText() {
        return this != PGS;
    }

    /**
     * The name like people know it.
     */
    @NotNull
    public String getDisplayName() {
        return this.displayName;
    }

}
