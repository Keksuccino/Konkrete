package de.keksuccino.persephone.media.video.audio;

import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * The speaker that a channel of a video is made for. {@link ChannelMixer} needs this to mix surround sound.<br><br>
 *
 * The order is important: it's the one of the channel masks in WAVE, FLAC and QuickTime files, where the lowest bit stands for the first speaker. See {@link #fromMask(int, int)}.
 */
public enum Speaker {

    FRONT_LEFT,
    FRONT_RIGHT,
    /** Mostly speech. It's also the speaker of mono sound. */
    FRONT_CENTER,
    /** The subwoofer, which is the ".1" in names like 5.1. It only has additional bass effects, never something important. */
    LOW_FREQUENCY,
    BACK_LEFT,
    BACK_RIGHT,
    FRONT_LEFT_OF_CENTER,
    FRONT_RIGHT_OF_CENTER,
    BACK_CENTER,
    SIDE_LEFT,
    SIDE_RIGHT,
    TOP_CENTER,
    TOP_FRONT_LEFT,
    TOP_FRONT_CENTER,
    TOP_FRONT_RIGHT,
    TOP_BACK_LEFT,
    TOP_BACK_CENTER,
    TOP_BACK_RIGHT,
    /** Everything else. Such channels don't get played, because nobody knows what's in there. */
    UNKNOWN;

    private static final Speaker[] SURROUND_7_1 = { FRONT_LEFT, FRONT_RIGHT, FRONT_CENTER, LOW_FREQUENCY, BACK_LEFT, BACK_RIGHT, SIDE_LEFT, SIDE_RIGHT };
    private static final Speaker[] VALUES = values();
    /** All speakers except for {@link #UNKNOWN} have a bit. */
    private static final int MASK_BITS = VALUES.length - 1;

    /**
     * Returns the speakers for files that only tell the number of their channels. It's the order that WAVE and FLAC use (RFC 9639, section 9.1.3). Vorbis and Opus have their own one, see
     * {@link #getVorbisDefaults(int)}.
     *
     * @param channels At least 1. More than 8 channels don't have a common order, but the usual ones extend 7.1 sound with more speakers behind it. So the first 8 channels count as 7.1 then, and all
     *                 others are {@link #UNKNOWN}.
     * @return A new array with one speaker for every channel.
     */
    @NotNull
    public static Speaker @NotNull [] getDefaults(int channels) {
        return switch (channels) {
            case 1 -> new Speaker[] { FRONT_CENTER };
            case 2 -> new Speaker[] { FRONT_LEFT, FRONT_RIGHT };
            case 3 -> new Speaker[] { FRONT_LEFT, FRONT_RIGHT, FRONT_CENTER };
            case 4 -> new Speaker[] { FRONT_LEFT, FRONT_RIGHT, BACK_LEFT, BACK_RIGHT };
            case 5 -> new Speaker[] { FRONT_LEFT, FRONT_RIGHT, FRONT_CENTER, BACK_LEFT, BACK_RIGHT };
            case 6 -> new Speaker[] { FRONT_LEFT, FRONT_RIGHT, FRONT_CENTER, LOW_FREQUENCY, BACK_LEFT, BACK_RIGHT };
            case 7 -> new Speaker[] { FRONT_LEFT, FRONT_RIGHT, FRONT_CENTER, LOW_FREQUENCY, BACK_CENTER, SIDE_LEFT, SIDE_RIGHT };
            default -> {
                Speaker[] speakers = new Speaker[channels];
                Arrays.fill(speakers, UNKNOWN);
                System.arraycopy(SURROUND_7_1, 0, speakers, 0, SURROUND_7_1.length);
                yield speakers;
            }
        };
    }

    /**
     * Returns the speakers for Vorbis and Opus, which have another order than all other codecs (section 4.3.9 of the Vorbis I specification and RFC 7845, section 5.1.1.2).
     *
     * @param channels At least 1. The specifications have no order for more than 8 channels, so {@link #getDefaults(int)} decides then.
     * @return A new array with one speaker for every channel.
     */
    @NotNull
    public static Speaker @NotNull [] getVorbisDefaults(int channels) {
        return switch (channels) {
            case 3 -> new Speaker[] { FRONT_LEFT, FRONT_CENTER, FRONT_RIGHT };
            case 5 -> new Speaker[] { FRONT_LEFT, FRONT_CENTER, FRONT_RIGHT, BACK_LEFT, BACK_RIGHT };
            case 6 -> new Speaker[] { FRONT_LEFT, FRONT_CENTER, FRONT_RIGHT, BACK_LEFT, BACK_RIGHT, LOW_FREQUENCY };
            case 7 -> new Speaker[] { FRONT_LEFT, FRONT_CENTER, FRONT_RIGHT, SIDE_LEFT, SIDE_RIGHT, BACK_CENTER, LOW_FREQUENCY };
            case 8 -> new Speaker[] { FRONT_LEFT, FRONT_CENTER, FRONT_RIGHT, SIDE_LEFT, SIDE_RIGHT, BACK_LEFT, BACK_RIGHT, LOW_FREQUENCY };
            default -> getDefaults(channels);
        };
    }

    /**
     * Returns the speakers for a channel mask: the first channel belongs to the lowest bit that is set, the second channel to the next one, and so on.
     *
     * @param channels Number of channels, at least 1.
     * @param mask The mask of the file. Mono and stereo sound doesn't need one, so it gets ignored there. If no bit of a known speaker is set, the file doesn't really tell its speakers, and
     *             {@link #getDefaults(int)} decides.
     * @return A new array with one speaker for every channel. Channels without a bit are {@link #UNKNOWN}.
     */
    @NotNull
    public static Speaker @NotNull [] fromMask(int channels, int mask) {
        int bits = mask & ((1 << MASK_BITS) - 1);
        if ((channels <= 2) || (bits == 0)) return getDefaults(channels);
        Speaker[] speakers = new Speaker[channels];
        for (int i = 0; i < channels; i++) {
            speakers[i] = (bits != 0) ? VALUES[Integer.numberOfTrailingZeros(bits)] : UNKNOWN;
            bits &= bits - 1;
        }
        return speakers;
    }

}
