package de.keksuccino.persephone.media.video.ac3;

import de.keksuccino.persephone.media.video.audio.PacketBitReader;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

/**
 * Channel coupling (section 6.4 of the specification). The ear can't hear the fine details of high frequencies, so channels can share one spectrum there, the coupling channel. Each of them only has
 * its own volume for every band of it, the coupling coordinates.<br><br>
 *
 * Every block of a frame has its own object. Its settings stay like in the block before until something new comes.<br><br>
 *
 * E-AC-3 also has "enhanced coupling" (section E.2.5), which <b>must stay unsupported for legal reasons</b>: there are patents on ways to decode it. No known encoder uses it, and FFmpeg doesn't support
 * it either.
 */
final class Coupling {

    private static final int FIRST_BIN = 37;
    /** Coordinates can have values from 0 to 8. */
    private static final float MAX_COORDINATE = 8.0F;

    /** cplinu, if this block uses coupling. Everything else in here only counts if it does. */
    boolean used;
    /** chincpl, which channels are coupled. All of them are false if coupling isn't used. */
    final boolean[] coupled = new boolean[ChannelMode.MAX_CHANNELS];
    /** The first bin of the coupling channel, where the coupled channels end. */
    int start;
    /** The bin behind the last one of the coupling channel. */
    int end;
    /** phsflginu. */
    private boolean phaseFlagsUsed;
    private final BandStructure bands = new BandStructure(FIRST_BIN, 8, 10, 11, 13, 14, 15, 16, 17);
    private final float[][] coordinates = new float[ChannelMode.MAX_CHANNELS][BandStructure.MAX_BANDS];
    /** If a channel got coordinates since it's coupled. */
    private final boolean[] coordinatesKnown = new boolean[ChannelMode.MAX_CHANNELS];
    /** If the second channel of a stereo frame is the opposite of the coupling channel in a band. */
    private final boolean[] phaseFlags = new boolean[BandStructure.MAX_BANDS];

    /**
     * Has to be called for the first block of every frame.
     */
    void reset() {
        this.disable();
        this.bands.reset();
        Arrays.fill(this.phaseFlags, false);
    }

    /**
     * For blocks without coupling. When it starts again later, most settings have to be new.
     */
    void disable() {
        this.used = false;
        Arrays.fill(this.coupled, false);
        Arrays.fill(this.coordinatesKnown, false);
    }

    /**
     * Takes everything from the block before.
     */
    void copyFrom(@NotNull Coupling other) {
        this.used = other.used;
        this.start = other.start;
        this.end = other.end;
        this.phaseFlagsUsed = other.phaseFlagsUsed;
        this.bands.copyFrom(other.bands);
        System.arraycopy(other.phaseFlags, 0, this.phaseFlags, 0, BandStructure.MAX_BANDS);
        for (int channel = 0; channel < ChannelMode.MAX_CHANNELS; channel++) {
            this.coupled[channel] = other.coupled[channel];
            this.coordinatesKnown[channel] = other.coordinatesKnown[channel];
            if (other.coordinatesKnown[channel]) System.arraycopy(other.coordinates[channel], 0, this.coordinates[channel], 0, BandStructure.MAX_BANDS);
        }
    }

    /**
     * Reads which channels and frequencies are coupled, for blocks that use coupling.
     *
     * @param extension The spectral extension of the same block. NULL for AC-3, which doesn't have it.
     * @return False if that's broken, or if it's enhanced coupling.
     */
    boolean readStrategy(@NotNull PacketBitReader reader, @NotNull ChannelMode mode, @Nullable SpectralExtension extension) {
        // Coupling needs at least two channels that belong together
        if (mode.ordinal() < ChannelMode.STEREO.ordinal()) return false;
        if ((extension != null) && reader.readFlag()) return false; // ecplinu
        this.used = true;
        int count = 0;
        for (int channel = 0; channel < mode.channels; channel++) {
            this.coupled[channel] = ((extension != null) && (mode == ChannelMode.STEREO)) || reader.readFlag();
            if (this.coupled[channel]) {
                count++;
            } else {
                this.coordinatesKnown[channel] = false;
            }
        }
        this.phaseFlagsUsed = (mode == ChannelMode.STEREO) && reader.readFlag();
        int firstSubBand = reader.read(4);
        // It ends where the spectral extension starts. The first sub-band of that one is a bit lower, so the numbers are different by 1
        int endSubBand = ((extension != null) && extension.used) ? (extension.firstSubBand - 1) : (reader.read(4) + 3);
        if ((count < 2) || (firstSubBand >= endSubBand)) return false;
        this.start = this.bands.getStart(firstSubBand);
        this.end = this.bands.getStart(endSubBand);
        // AC-3 always has them
        this.bands.update(((extension == null) || reader.readFlag()) ? reader : null, firstSubBand, endSubBand);
        return true;
    }

    /**
     * Reads new coordinates for the channels that have some (section 6.4.3). The others keep the ones from the block before.
     *
     * @param firstImplied If channels without coordinates always get some, so there is no flag for them. That's the case for E-AC-3.
     * @return False if a channel doesn't have any.
     */
    boolean readCoordinates(@NotNull PacketBitReader reader, boolean firstImplied) {
        boolean changed = false;
        for (int channel = 0; channel < ChannelMode.MAX_CHANNELS; channel++) {
            if (!this.coupled[channel]) continue;
            if ((firstImplied && !this.coordinatesKnown[channel]) || reader.readFlag()) {
                int masterExponent = 3 * reader.read(2);
                for (int band = 0; band < this.bands.count; band++) {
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
            for (int band = 0; band < this.bands.count; band++) this.phaseFlags[band] = reader.readFlag();
        }
        return true;
    }

    /**
     * Calculates the high frequencies of a coupled channel.
     *
     * @param couplingSpectrum The spectrum of the coupling channel. Its bins without a mantissa have to be 0.
     * @param noiseLevels How loud the noise is in every bin of the coupling channel, 0 for the ones with a mantissa.
     * @param spectrum The spectrum of the coupled channel.
     * @param noise Every channel gets its own noise, otherwise it would sound like it comes from the center. If it's null, there is none.
     */
    void decouple(int channel, float @NotNull [] couplingSpectrum, float @NotNull [] noiseLevels, float @NotNull [] spectrum, @Nullable NoiseGenerator noise) {
        int bin = this.start;
        for (int band = 0; band < this.bands.count; band++) {
            float factor = this.coordinates[channel][band];
            if (this.phaseFlagsUsed && (channel == 1) && this.phaseFlags[band]) factor = -factor;
            int bandEnd = this.bands.ends[band];
            if (noise == null) {
                for (; bin < bandEnd; bin++) spectrum[bin] = couplingSpectrum[bin] * factor;
            } else {
                for (; bin < bandEnd; bin++) spectrum[bin] = (couplingSpectrum[bin] + (noise.next() * noiseLevels[bin])) * factor;
            }
        }
    }

}
