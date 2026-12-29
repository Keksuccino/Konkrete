package de.keksuccino.persephone.media.video;

import org.jetbrains.annotations.NotNull;

/**
 * The supported codecs for the sound of a video.
 */
public enum AudioCodec {

    VORBIS("Vorbis"),
    OPUS("Opus");

    @NotNull
    private final String displayName;

    AudioCodec(@NotNull String displayName) {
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
