package de.keksuccino.persephone.media.video.ac3;

import de.keksuccino.persephone.media.video.audio.PacketBitReader;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

/**
 * Channel coupling (section 6.4 of the specification). The ear can't hear the fine details of high frequencies, so channels can share one spectrum there, the coupling channel. Each of them only has
 * its own volume for every band of it, the coupling coordinates.
 */
final class Coupling {

    /** The first bin that can be coupled. After that come sub-bands with 12 bins each. */
    private static final int FIRST_BIN = 37;
    private static final int SUB_BAND_BINS = 12;
    private static final int MAX_BANDS = 18;
    /** Coordinates can have values from 0 to 8. */
    private static final float MAX_COORDINATE = 8.0F;

    /** cplinu, if this block uses coupling. Everything else in here only counts if it does. */
    boolean used;
    /** chincpl, which channels are coupled. All of them are false if coupling isn't used. */
    final boolean[] coupled = new boolean[ChannelMode.MAX_CHANNELS];
    /** cplbegf, the number of the first sub-band. */
    int firstSubBand;
    /** The first bin of the coupling channel, where the coupled channels end. */
    int start;
    /** The bin behind the last one of the coupling channel. */
    int end;
    /** phsflginu. */
    private boolean phaseFlagsUsed;
    /** Several sub-bands can be combined to one band. */
    private int bands;
    /** The bin behind the last one of every band. */
    private final int[] bandEnds = new int[MAX_BANDS];
    private final float[][] coordinates = new float[ChannelMode.MAX_CHANNELS][MAX_BANDS];
    /** If a channel got coordinates since it's coupled. */
    private final boolean[] coordinatesKnown = new boolean[ChannelMode.MAX_CHANNELS];
    /** If the second channel of a stereo frame is the opposite of the coupling channel in a band. */
    private final boolean[] phaseFlags = new boolean[MAX_BANDS];

    void startFrame() {
        this.disable();
        Arrays.fill(this.phaseFlags, false);
    }

    private void disable() {
        this.used = false;
        Arrays.fill(this.coupled, false);
        Arrays.fill(this.coordinatesKnown, false);
    }

    /**
     * Reads which channels and frequencies are coupled.
     *
     * @return False if that's broken.
     */
    boolean readStrategy(@NotNull PacketBitReader reader, @NotNull ChannelMode mode) {
        if (!reader.readFlag()) {
            this.disable();
            return true;
        }
        // Coupling needs at least two channels that belong together
        if (mode.ordinal() < ChannelMode.STEREO.ordinal()) return false;
        this.used = true;
        int count = 0;
        for (int channel = 0; channel < mode.channels; channel++) {
            this.coupled[channel] = reader.readFlag();
            if (this.coupled[channel]) {
                count++;
            } else {
                this.coordinatesKnown[channel] = false;
            }
        }
        this.phaseFlagsUsed = (mode == ChannelMode.STEREO) && reader.readFlag();
        this.firstSubBand = reader.read(4);
        int endSubBand = reader.read(4) + 3;
        if ((count < 2) || (this.firstSubBand >= endSubBand)) return false;
        this.start = FIRST_BIN + (this.firstSubBand * SUB_BAND_BINS);
        this.end = FIRST_BIN + (endSubBand * SUB_BAND_BINS);
        this.bands = 1;
        for (int subBand = this.firstSubBand + 1; subBand < endSubBand; subBand++) {
            // cplbndstrc, if the sub-band belongs to the same band as the one before
            if (reader.readFlag()) continue;
            this.bandEnds[this.bands - 1] = FIRST_BIN + (subBand * SUB_BAND_BINS);
            this.bands++;
        }
        this.bandEnds[this.bands - 1] = this.end;
        return true;
    }

    /**
     * Reads new coordinates for the channels that have some (section 6.4.3). The others keep the ones from the block before.
     *
     * @return False if a channel doesn't have any.
     */
    boolean readCoordinates(@NotNull PacketBitReader reader) {
        boolean changed = false;
        for (int channel = 0; channel < ChannelMode.MAX_CHANNELS; channel++) {
            if (!this.coupled[channel]) continue;
            if (reader.readFlag()) {
                int masterExponent = 3 * reader.read(2);
                for (int band = 0; band < this.bands; band++) {
                    int exponent = reader.read(4);
                    int mantissa = reader.read(4);
                    // The mantissa has a hidden highest bit, except for the smallest values
                    float value = (exponent == 15) ? (mantissa / 16.0F) : ((mantissa + 16) / 32.0F);
                    this.coordinates[channel][band] = Math.scalb(value * MAX_COORDINATE, -(exponent + masterExponent));
                }
                this.coordinatesKnown[channel] = true;
                changed = true;
            } else if (!this.coordinatesKnown[channel]) {
                return false;
            }
        }
        if (this.phaseFlagsUsed && changed) {
            for (int band = 0; band < this.bands; band++) this.phaseFlags[band] = reader.readFlag();
        }
        return true;
    }

    /**
     * Calculates the high frequencies of a coupled channel.
     *
     * @param couplingChannel The coupling channel. Its bins without a mantissa have to be 0 in its spectrum.
     * @param spectrum The spectrum of the coupled channel.
     * @param noise Fills bins without a mantissa. Every channel gets its own noise, otherwise it would sound like it comes from the center. If it's null, they are 0.
     */
    void decouple(int channel, @NotNull CodedChannel couplingChannel, float @NotNull [] couplingSpectrum, float @NotNull [] spectrum, @Nullable NoiseGenerator noise) {
        int bin = this.start;
        for (int band = 0; band < this.bands; band++) {
            float factor = this.coordinates[channel][band];
            if (this.phaseFlagsUsed && (channel == 1) && this.phaseFlags[band]) factor = -factor;
            int end = this.bandEnds[band];
            if (noise == null) {
                for (; bin < end; bin++) spectrum[bin] = couplingSpectrum[bin] * factor;
            } else {
                for (; bin < end; bin++) {
                    float value = (couplingChannel.quantizers[bin] != 0) ? couplingSpectrum[bin] : (noise.next() * MantissaReader.getScale(couplingChannel.exponents[bin]));
                    spectrum[bin] = value * factor;
                }
            }
        }
    }

}
