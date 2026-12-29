package de.keksuccino.persephone.media.video.mp4;

import org.jetbrains.annotations.NotNull;

/**
 * What samples in movie fragments have if their fragment doesn't tell it (Track Extends Box, trex, ISO/IEC 14496-12, section 8.8.3).
 *
 * @param description Number of the sample entry, starting with 1.
 * @param duration In ticks of the track.
 * @param size In bytes.
 * @param flags See {@link FragmentReader#isKeyFrame()}.
 */
record FragmentDefaults(int description, long duration, long size, int flags) {

    static final int BOX_SIZE = 24;
    static final FragmentDefaults NONE = new FragmentDefaults(1, 0, 0, 0);

    /**
     * Reads the content of the box that the reader has loaded.
     */
    @NotNull
    static FragmentDefaults read(@NotNull BoxReader reader) {
        return new FragmentDefaults(reader.getInt(8), reader.getUnsignedInt(12), reader.getUnsignedInt(16), reader.getInt(20));
    }

}
