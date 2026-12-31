package de.keksuccino.persephone.media.video.ac3;

import de.keksuccino.persephone.media.video.audio.PacketBitReader;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Spectral extension (section E.2.6 of the specification), which only E-AC-3 has. Low bitrates have no bits for the highest frequencies. So channels can leave them out, and the decoder makes them from
 * copies of lower frequencies, mixed with noise. The frame only has a volume for every band, the coordinates.<br><br>
 *
 * Every block of a frame has its own object. Its settings stay like in the block before until something new comes.
 */
final class SpectralExtension {

    private static final int FIRST_BIN = 25;
    /** Coordinates have to be multiplied with this. */
    private static final float SCALE = 32.0F;
    /** The noise needs a variance of 1, and the one of {@link NoiseGenerator} is 1/6. */
    private static final float NOISE_SCALE = (float) Math.sqrt(6.0D);
    /** Table E.2.12: the factors of the filter for borders, for every code. It changes 5 bins and is symmetric, so there are only the factors from its edge to its middle. */
    private static final float[][] BORDER_FACTORS = new float[32][3];

    static {
        for (int code = 0; code < BORDER_FACTORS.length; code++) {
            for (int i = 0; i < BORDER_FACTORS[code].length; i++) BORDER_FACTORS[code][i] = (float) Math.pow(2.0D, ((code + 1) * (i + 1)) / -15.0D);
        }
    }

    /** spxinu, if this block uses spectral extension. Everything else in here only counts if it does. */
    boolean used;
    /** chinspx, which channels get extended. All of them are false if spectral extension isn't used. */
    final boolean[] extended = new boolean[ChannelMode.MAX_CHANNELS];
    /** The number of the first sub-band that gets made. */
    int firstSubBand;
    /** The first bin that gets made. The extended channels end there in the frame. */
    int start;
    /** The bin behind the last one that gets made. */
    private int end;
    /** The first bin that gets copied. The last one is right before {@link #start}. */
    private int copyStart;
    private final BandStructure bands = new BandStructure(FIRST_BIN, 8, 10, 12, 14, 16);
    /** If a channel got coordinates since it's extended. */
    private final boolean[] coordinatesKnown = new boolean[ChannelMode.MAX_CHANNELS];
    /** The volume of the copied bins and of the noise, for every channel and band. */
    private final float[][] signalFactors = new float[ChannelMode.MAX_CHANNELS][BandStructure.MAX_BANDS];
    private final float[][] noiseFactors = new float[ChannelMode.MAX_CHANNELS][BandStructure.MAX_BANDS];
    /** The root mean square of the copied bins of every band. The noise has to be as loud as them. */
    private final float[] levels = new float[BandStructure.MAX_BANDS];

    /**
     * Has to be called for the first block of every frame.
     */
    void reset() {
        this.bands.reset();
        this.disable();
    }

    private void disable() {
        this.used = false;
        Arrays.fill(this.extended, false);
        Arrays.fill(this.coordinatesKnown, false);
    }

    /**
     * Takes everything from the block before.
     */
    void copyFrom(@NotNull SpectralExtension other) {
        this.used = other.used;
        this.firstSubBand = other.firstSubBand;
        this.start = other.start;
        this.end = other.end;
        this.copyStart = other.copyStart;
        this.bands.copyFrom(other.bands);
        for (int channel = 0; channel < ChannelMode.MAX_CHANNELS; channel++) {
            this.extended[channel] = other.extended[channel];
            this.coordinatesKnown[channel] = other.coordinatesKnown[channel];
            if (!other.coordinatesKnown[channel]) continue;
            System.arraycopy(other.signalFactors[channel], 0, this.signalFactors[channel], 0, BandStructure.MAX_BANDS);
            System.arraycopy(other.noiseFactors[channel], 0, this.noiseFactors[channel], 0, BandStructure.MAX_BANDS);
        }
    }

    /**
     * Reads which channels and frequencies get extended.
     *
     * @return False if that's broken.
     */
    boolean readStrategy(@NotNull PacketBitReader reader, @NotNull ChannelMode mode) {
        if (!reader.readFlag()) {
            this.disable();
            return true;
        }
        this.used = true;
        for (int channel = 0; channel < mode.channels; channel++) {
            this.extended[channel] = (mode == ChannelMode.MONO) || reader.readFlag();
            if (!this.extended[channel]) this.coordinatesKnown[channel] = false;
        }
        this.copyStart = this.bands.getStart(reader.read(2));
        // See table E.2.11
        int beginCode = reader.read(3);
        int endCode = reader.read(3);
        this.firstSubBand = (beginCode < 6) ? (beginCode + 2) : ((2 * beginCode) - 3);
        int endSubBand = (endCode < 3) ? (endCode + 5) : ((2 * endCode) + 3);
        this.start = this.bands.getStart(this.firstSubBand);
        this.end = this.bands.getStart(endSubBand);
        if ((this.firstSubBand >= endSubBand) || (this.copyStart >= this.start)) return false;
        this.bands.update(reader.readFlag() ? reader : null, this.firstSubBand, endSubBand);
        return true;
    }

    /**
     * Reads new coordinates for the channels that have some (section E.2.6.3). The others keep the ones from the block before.
     */
    void readCoordinates(@NotNull PacketBitReader reader) {
        for (int channel = 0; channel < ChannelMode.MAX_CHANNELS; channel++) {
            if (!this.extended[channel] || (this.coordinatesKnown[channel] && !reader.readFlag())) continue;
            this.coordinatesKnown[channel] = true;
            float noiseOffset = reader.read(5) / 32.0F;
            int masterExponent = 3 * reader.read(2);
            int bin = this.start;
            for (int band = 0; band < this.bands.count; band++) {
                int exponent = reader.read(4);
                int mantissa = reader.read(2);
                // The mantissa has a hidden highest bit, except for the smallest values
                float value = (exponent == 15) ? (mantissa / 4.0F) : ((mantissa + 4) / 8.0F);
                float coordinate = Math.scalb(value * SCALE, -(exponent + masterExponent));
                // The higher the middle of the band, the more noise it gets
                int bandEnd = this.bands.ends[band];
                float noise = Math.clamp(((0.5F * (bin + bandEnd)) / this.end) - noiseOffset, 0.0F, 1.0F);
                this.signalFactors[channel][band] = coordinate * (float) Math.sqrt(1.0F - noise);
                this.noiseFactors[channel][band] = coordinate * (float) Math.sqrt(noise) * NOISE_SCALE;
                bin = bandEnd;
            }
        }
    }

    /**
     * Makes the high frequencies of an extended channel (section E.2.6.4).
     *
     * @param spectrum The spectrum of the channel, which has to be finished below {@link #start}.
     * @param borderCode spxattencod, how much the bins around the borders between copies get reduced, because two bins that aren't neighbors in the original can sound like a wrong tone there. A
     *                   negative number leaves them like they are.
     */
    void extend(int channel, float @NotNull [] spectrum, int borderCode, @NotNull NoiseGenerator noise) {
        // The filter needs all copies, and the levels have to be the ones from before the filter. So these steps can't be done band by band
        int borders = this.copyBins(spectrum);
        if (borderCode >= 0) this.filterBorders(spectrum, borders, BORDER_FACTORS[borderCode]);
        int bin = this.start;
        for (int band = 0; band < this.bands.count; band++) {
            float signalFactor = this.signalFactors[channel][band];
            float noiseFactor = this.noiseFactors[channel][band] * this.levels[band];
            for (int bandEnd = this.bands.ends[band]; bin < bandEnd; bin++) spectrum[bin] = (spectrum[bin] * signalFactor) + (noise.next() * noiseFactor);
        }
    }

    /**
     * Fills all bands with copies, and calculates their {@link #levels}.
     *
     * @return A bit for every band that has a border in front of it, because its first bin isn't the next one after the last bin of the band before. The lowest bit is for the first band.
     */
    private int copyBins(float @NotNull [] spectrum) {
        int borders = 1;
        int source = this.copyStart;
        int bin = this.start;
        for (int band = 0; band < this.bands.count; band++) {
            int bandEnd = this.bands.ends[band];
            int size = bandEnd - bin;
            if ((source + size) > this.start) {
                source = this.copyStart;
                borders |= 1 << band;
            }
            float energy = 0.0F;
            for (; bin < bandEnd; bin++) {
                // Only happens in bands that are larger than the whole part that gets copied
                if (source == this.start) source = this.copyStart;
                float value = spectrum[source++];
                spectrum[bin] = value;
                energy += value * value;
            }
            this.levels[band] = (float) Math.sqrt(energy / size);
        }
        return borders;
    }

    private void filterBorders(float @NotNull [] spectrum, int borders, float @NotNull [] factors) {
        int bin = this.start;
        for (int band = 0; band < this.bands.count; band++) {
            if ((borders & (1 << band)) != 0) {
                spectrum[bin - 2] *= factors[0];
                spectrum[bin - 1] *= factors[1];
                spectrum[bin] *= factors[2];
                spectrum[bin + 1] *= factors[1];
                spectrum[bin + 2] *= factors[0];
            }
            bin = this.bands.ends[band];
        }
    }

}
