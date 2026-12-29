package de.keksuccino.persephone.media.video.av1.grain;

import de.keksuccino.persephone.media.video.av1.header.FilmGrainParams;
import org.jetbrains.annotations.NotNull;

import static de.keksuccino.persephone.media.util.ByteAccess.LONGS;

/**
 * The film grain of the luma plane.
 */
final class LumaGrain {

    final GrainTemplate template = new GrainTemplate(GrainTemplate.LUMA_WIDTH, GrainTemplate.LUMA_HEIGHT);
    private final NoiseTable table = new NoiseTable();
    private int seed;
    private boolean overlap;

    void prepare(@NotNull FilmGrainParams params, int @NotNull [] scaling) {
        this.seed = params.grainSeed;
        this.overlap = params.overlapFlag;
        this.template.generate(params.grainSeed, params.grainScaleShift, params.arCoeffsY, params.arCoeffLag, params.arCoeffShift, null);
        this.table.update(scaling, params.grainScaling, true, params.clipToRestrictedRange ? 16 : 0, params.clipToRestrictedRange ? 235 : 255);
    }

    /**
     * Writes a row of luma pixels with their noise into the target.<br>
     * Where two blocks of noise overlap, this also overwrites the next row of the target for a moment. So the rows have to be done from the top to the bottom, at least
     * the 32 rows of the same block. It can write up to 31 bytes more than the width.
     *
     * @param stride Distance between two rows of the target.
     * @param y Number of the row in the picture.
     */
    void writeRow(byte @NotNull [] source, int sourcePosition, byte @NotNull [] target, int position, int stride, int width, int y) {
        // The target holds the noise until the pixels replace it
        GrainRows.writeLuma(this.template.grain, this.seed, y >> 5, y & 31, target, position, stride, width, this.overlap);
        byte[] table = this.table.entries;
        for (int x = 0; x < width; x += 8) {
            long pixels = (long) LONGS.get(source, sourcePosition + x);
            long noise = (long) LONGS.get(target, position + x);
            long even = NoiseTable.lookup(table, ((pixels & GrainRows.EVEN) << 8) | (noise & GrainRows.EVEN));
            long odd = NoiseTable.lookup(table, (pixels & ~GrainRows.EVEN) | ((noise >>> 8) & GrainRows.EVEN));
            LONGS.set(target, position + x, even | (odd << 8));
        }
    }

}
