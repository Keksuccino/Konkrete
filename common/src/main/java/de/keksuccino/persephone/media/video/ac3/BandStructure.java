package de.keksuccino.persephone.media.video.ac3;

import de.keksuccino.persephone.media.video.audio.PacketBitReader;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * How a part of the spectrum is divided into bands, for {@link Coupling} and {@link SpectralExtension}. It has sub-bands with 12 bins each, and neighbors can be joined to one band. All bins of a band
 * share the same coordinate.
 */
final class BandStructure {

    /** Coupling can have that many. Spectral extension has fewer. */
    static final int MAX_BANDS = 18;

    private static final int SUB_BAND_BINS = 12;

    /** The first bin of sub-band 0. */
    private final int firstBin;
    private final int defaults;
    /** A bit for every sub-band that belongs to the same band as the one before it. The lowest bit is for sub-band 0. */
    private int joined;
    /** The number of bands. */
    int count;
    /** The bin behind the last one of every band. */
    final int[] ends = new int[MAX_BANDS];

    /**
     * @param firstBin The first bin of sub-band 0.
     * @param joinedByDefault The sub-bands that belong to the same band as the one before them, as long as the frame doesn't tell it. Only E-AC-3 has a default.
     */
    BandStructure(int firstBin, int @NotNull ... joinedByDefault) {
        this.firstBin = firstBin;
        int defaults = 0;
        for (int subBand : joinedByDefault) defaults |= 1 << subBand;
        this.defaults = defaults;
    }

    /**
     * Has to be called at the start of every frame.
     */
    void reset() {
        this.joined = this.defaults;
        this.count = 0;
    }

    void copyFrom(@NotNull BandStructure other) {
        this.joined = other.joined;
        this.count = other.count;
        System.arraycopy(other.ends, 0, this.ends, 0, other.count);
    }

    /**
     * Returns the first bin of a sub-band.
     */
    int getStart(int subBand) {
        return this.firstBin + (subBand * SUB_BAND_BINS);
    }

    /**
     * Changes the bands.
     *
     * @param reader Reads which sub-bands are joined. If it's null, that stays like it was.
     * @param first The first sub-band.
     * @param end The sub-band behind the last one. There has to be at least one sub-band.
     */
    void update(@Nullable PacketBitReader reader, int first, int end) {
        this.count = 0;
        for (int subBand = first + 1; subBand < end; subBand++) {
            int bit = 1 << subBand;
            if (reader != null) this.joined = reader.readFlag() ? (this.joined | bit) : (this.joined & ~bit);
            if ((this.joined & bit) == 0) this.ends[this.count++] = this.getStart(subBand);
        }
        this.ends[this.count++] = this.getStart(end);
    }

}
