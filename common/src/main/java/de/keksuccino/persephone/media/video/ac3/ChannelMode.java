package de.keksuccino.persephone.media.video.ac3;

import de.keksuccino.persephone.media.video.audio.Speaker;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * acmod, which channels a frame has (table 4.3 of the specification). The channel for low frequencies comes in addition to these.
 */
enum ChannelMode {

    /**
     * Two mono programs that have nothing to do with each other, like two languages (1+1). Playing both of them at the same time would only be confusing, so just the first one gets heard.
     */
    TWO_PROGRAMS(Speaker.FRONT_CENTER, Speaker.UNKNOWN),
    MONO(Speaker.FRONT_CENTER),
    STEREO(Speaker.FRONT_LEFT, Speaker.FRONT_RIGHT),
    FRONT_3(Speaker.FRONT_LEFT, Speaker.FRONT_CENTER, Speaker.FRONT_RIGHT),
    FRONT_2_BACK_1(Speaker.FRONT_LEFT, Speaker.FRONT_RIGHT, Speaker.BACK_CENTER),
    FRONT_3_BACK_1(Speaker.FRONT_LEFT, Speaker.FRONT_CENTER, Speaker.FRONT_RIGHT, Speaker.BACK_CENTER),
    FRONT_2_SIDE_2(Speaker.FRONT_LEFT, Speaker.FRONT_RIGHT, Speaker.SIDE_LEFT, Speaker.SIDE_RIGHT),
    FRONT_3_SIDE_2(Speaker.FRONT_LEFT, Speaker.FRONT_CENTER, Speaker.FRONT_RIGHT, Speaker.SIDE_LEFT, Speaker.SIDE_RIGHT);

    /** The most channels that a mode can have. */
    static final int MAX_CHANNELS = 5;

    private static final ChannelMode[] VALUES = values();
    /** The bits in a channel map of E-AC-3 that stand for two channels, like the left and the right one in the back. */
    private static final int LOCATION_PAIRS = 0b0000_0110_0111_0100;
    /** The bit for the low frequencies. */
    private static final int LOW_FREQUENCY_LOCATION = 1;

    /** nfchans of the specification. */
    final int channels;
    /** The speakers of all channels in the order of the frame, without and with the one for low frequencies. Don't change them. */
    private final Speaker[] speakers;
    private final Speaker[] speakersWithLowFrequency;
    /** See {@link #getLocations(boolean)}, without the one for low frequencies. */
    private final int locations;

    ChannelMode(@NotNull Speaker @NotNull ... speakers) {
        this.channels = speakers.length;
        this.speakers = speakers;
        this.speakersWithLowFrequency = Arrays.copyOf(speakers, speakers.length + 1);
        this.speakersWithLowFrequency[speakers.length] = Speaker.LOW_FREQUENCY;
        int locations = 0;
        for (Speaker speaker : speakers) locations |= getLocation(speaker);
        this.locations = locations;
    }

    private static int getLocation(@NotNull Speaker speaker) {
        return switch (speaker) {
            case FRONT_LEFT -> 1 << 15;
            case FRONT_CENTER -> 1 << 14;
            case FRONT_RIGHT -> 1 << 13;
            case SIDE_LEFT -> 1 << 12;
            case SIDE_RIGHT -> 1 << 11;
            case BACK_CENTER -> 1 << 8;
            // The second program has no speaker. It only has to count as another channel
            default -> 1 << 7;
        };
    }

    /**
     * @param code 0 to 7.
     */
    @NotNull
    static ChannelMode of(int code) {
        return VALUES[code];
    }

    /**
     * Don't change the array, all decoders use the same one.
     */
    @NotNull
    Speaker @NotNull [] getSpeakers(boolean lowFrequency) {
        return lowFrequency ? this.speakersWithLowFrequency : this.speakers;
    }

    /**
     * Returns the locations of all channels, like in a channel map of E-AC-3 (chanmap, table E.1.4). Every location has a bit, and the highest one of 16 bits is for the left channel.
     */
    int getLocations(boolean lowFrequency) {
        return this.locations | (lowFrequency ? LOW_FREQUENCY_LOCATION : 0);
    }

    /**
     * Returns the number of channels in a channel map.
     */
    static int countChannels(int locations) {
        return Integer.bitCount(locations) + Integer.bitCount(locations & LOCATION_PAIRS);
    }

    /**
     * If there are three front channels, so the frame tells how loud the center has to be when the channels get mixed.
     */
    boolean hasCenterLevel() {
        return ((this.ordinal() & 1) != 0) && (this != MONO);
    }

    /**
     * If there is at least one channel at the side or in the back, so the frame tells how loud they have to be when the channels get mixed.
     */
    boolean hasSurroundLevel() {
        return (this.ordinal() & 4) != 0;
    }

}
