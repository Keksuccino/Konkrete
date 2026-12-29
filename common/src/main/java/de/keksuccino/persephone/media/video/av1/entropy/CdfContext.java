package de.keksuccino.persephone.media.video.av1.entropy;

import org.jetbrains.annotations.NotNull;

/**
 * A complete set of CDFs, the tables with the probabilities of all symbols (see the {@link de.keksuccino.persephone.media.video.av1.entropy package}). {@link Cdfs} describes
 * where every one of them is.<br><br>
 *
 * Reading symbols changes the CDFs, so every tile needs its own object. A frame has three kinds of them:
 * <ul>
 *     <li>{@link de.keksuccino.persephone.media.video.av1.frame.DecodingFrame#cdfs} are the ones that all tiles of the frame start with. They come from
 *     {@link #setDefaults(int)}, or they are a copy of what an earlier frame saved.</li>
 *     <li>{@link de.keksuccino.persephone.media.video.av1.parse.TileParser#cdfs} are the ones of a tile. They start as a copy ({@link #copyFrom(CdfContext)}), and
 *     {@link RangeDecoder} changes them with every symbol.</li>
 *     <li>{@link de.keksuccino.persephone.media.video.av1.frame.Av1Frame#cdfs} are the ones for later frames. {@link #saveFrom(CdfContext)} takes them over from one of the
 *     tiles after it got read completely, or from the start of the frame if the frame doesn't want to pass on its changes.</li>
 * </ul>
 */
public final class CdfContext {

    private static final long[] NON_COEFFICIENTS = DefaultCdfs.nonCoefficients();
    private static final long[][] COEFFICIENTS = {DefaultCdfs.coefficients(0), DefaultCdfs.coefficients(1), DefaultCdfs.coefficients(2), DefaultCdfs.coefficients(3)};
    /** The bits of the values, without the ones of the adaptation counter. */
    private static final long VALUES_MASK = (1L << 57) - 1L;

    final long @NotNull [] values = new long[Cdfs.LENGTH];

    /**
     * Sets all CDFs to the default values of the specification (init_non_coeff_cdfs and init_coeff_cdfs). Only for frames that don't start with the CDFs of an earlier frame.
     *
     * @param baseQIdx {@link de.keksuccino.persephone.media.video.av1.header.FrameHeader#baseQIdx}. It only selects one of the 4 sets of default values for the coefficients:
     *     up to 20, up to 60, up to 120, or above. All other CDFs have a single set.
     */
    public void setDefaults(int baseQIdx) {
        int qContext = (baseQIdx <= 20) ? 0 : (baseQIdx <= 60) ? 1 : (baseQIdx <= 120) ? 2 : 3;
        System.arraycopy(NON_COEFFICIENTS, 0, this.values, 0, Cdfs.NON_COEFFICIENT_LENGTH);
        System.arraycopy(COEFFICIENTS[qContext], 0, this.values, Cdfs.NON_COEFFICIENT_LENGTH, Cdfs.LENGTH - Cdfs.NON_COEFFICIENT_LENGTH);
    }

    /**
     * Copies all CDFs together with their adaptation counters. That's the right method for the start of a frame or a tile. {@link #saveFrom(CdfContext)} is the one for its
     * end.
     */
    public void copyFrom(@NotNull CdfContext source) {
        System.arraycopy(source.values, 0, this.values, 0, Cdfs.LENGTH);
    }

    /**
     * Takes over the CDFs that a tile ended with, so later frames can start with them. In contrast to {@link #copyFrom(CdfContext)}, all adaptation counters go back to their
     * start (load_cdfs of the specification), so the CDFs adapt quickly again in the next frame.
     */
    public void saveFrom(@NotNull CdfContext tile) {
        this.save(tile.values, NON_COEFFICIENTS, 0);
        this.save(tile.values, COEFFICIENTS[0], Cdfs.NON_COEFFICIENT_LENGTH);
    }

    /**
     * Copies the values of a part of the CDFs, with all adaptation counters at their start.
     *
     * @param defaults Any default values of the same CDFs. Only the bits of the counters come from them: a counter doesn't start with 0 in the packed format, but with a
     *     number that depends on how many symbols the CDF has, and the default values have the right one at every position.
     * @param offset Index of the first long of the part.
     */
    private void save(long[] source, long[] defaults, int offset) {
        long[] target = this.values;
        for (int i = 0; i < defaults.length; i++) {
            target[offset + i] = (source[offset + i] & VALUES_MASK) | (defaults[i] & ~VALUES_MASK);
        }
    }

}
