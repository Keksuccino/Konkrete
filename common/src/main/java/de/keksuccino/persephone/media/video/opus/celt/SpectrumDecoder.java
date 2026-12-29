package de.keksuccino.persephone.media.video.opus.celt;

import de.keksuccino.persephone.media.video.opus.RangeDecoder;
import org.jetbrains.annotations.NotNull;

/**
 * Decodes the normalized spectrum of a frame, band by band (RFC 6716, section 4.3.4). It gives bits that a band didn't need to the next ones, and chooses the source for the folding.
 */
final class SpectrumDecoder {

    private static final int BIT = Bands.BIT_FRACTIONS;
    private static final int MAX_BAND_BITS = 16383;

    /** For every band and channel, a bit mask of the blocks that have any sound. */
    final int[][] masks = new int[2][Bands.COUNT];

    private final BandDecoder bandDecoder;
    /** The finished bands of the frame as source for folding, starting with the first band. For joint stereo, only the first array gets used, for the mid channel. */
    private final float[][] folding = new float[2][Bands.EDGES[Bands.COUNT - 1] << Bands.MAX_SIZE_SHIFT];

    /**
     * @param mayInvert See {@link BandDecoder}.
     */
    SpectrumDecoder(boolean mayInvert) {
        this.bandDecoder = new BandDecoder(mayInvert);
    }

    /**
     * @param spectra One array per channel of the packet, full of zeros.
     * @param seed For the noise.
     * @return The new state of the noise generator.
     */
    int read(@NotNull RangeDecoder range, @NotNull FrameSettings frame, @NotNull BitAllocation allocation, float @NotNull [] @NotNull [] spectra, int seed) {
        BandDecoder decoder = this.bandDecoder;
        decoder.startFrame(range, frame, seed);
        int shift = frame.sizeShift;
        int start = frame.startBand;
        int[] edges = Bands.EDGES;
        int origin = edges[start] << shift;
        int total = (range.getSize() * 8 * BIT) - allocation.antiCollapseBits;
        int allBlocks = (1 << frame.getBlocks()) - 1;
        boolean dualStereo = allocation.dualStereo;
        int balance = allocation.balance;
        // The band behind the source for folding, or the first band if there is no source yet
        int foldingBand = start;
        boolean moveFolding = false;
        for (int band = start; band < frame.endBand; band++) {
            int offset = edges[band] << shift;
            int size = (edges[band + 1] << shift) - offset;
            int used = range.getUsedBitFractions();
            if (band > start) balance -= used;
            int free = total - used - 1;
            int bits = 0;
            if (band < allocation.codedBands) {
                // Section 4.3.4.1: what the bands before didn't need gets spread over the next 3 bands
                int share = balance / Math.min(allocation.codedBands - band, 3);
                bits = Math.max(Math.min(Math.min(free + 1, allocation.shapeBits[band] + share), MAX_BAND_BITS), 0);
            }
            if ((moveFolding || (foldingBand == start)) && ((band == (start + 1)) || ((offset - size) >= origin))) foldingBand = band;
            if (band == (start + 1)) this.extendFirstBand(frame, dualStereo);

            int source = BandDecoder.NO_FOLDING;
            int leftFill = allBlocks;
            int rightFill = allBlocks;
            if ((foldingBand > start) && ((frame.spread != FrameSettings.AGGRESSIVE_SPREAD) || (allBlocks > 1) || (frame.tfChanges[band] < 0))) {
                // The bins right before the folding band, but never less than the first band
                source = Math.max((edges[foldingBand] << shift) - origin - size, 0);
                leftFill = getSourceMask(this.masks[0], frame, band, foldingBand, origin + source, size);
                rightFill = getSourceMask(this.masks[1], frame, band, foldingBand, origin + source, size);
            }
            if (dualStereo && (band == allocation.intensityBand)) {
                // From here on, both channels have the same shape
                dualStereo = false;
                for (int i = 0; i < (offset - origin); i++) this.folding[0][i] = 0.5F * (this.folding[0][i] + this.folding[1][i]);
            }
            int target = (band < (frame.endBand - 1)) ? (offset - origin) : BandDecoder.NO_FOLDING;
            decoder.startBand(frame, band, free);
            if (dualStereo) {
                this.masks[0][band] = decoder.decode(spectra[0], offset, size, bits / 2, this.folding[0], source, target, 1.0F, leftFill);
                this.masks[1][band] = decoder.decode(spectra[1], offset, size, bits / 2, this.folding[1], source, target, 1.0F, rightFill);
            } else {
                int fill = leftFill | rightFill;
                int mask;
                if (frame.channels == 2) {
                    mask = decoder.decodeStereo(spectra[0], spectra[1], offset, size, bits, band >= allocation.intensityBand, this.folding[0], source, target, fill);
                } else {
                    mask = decoder.decode(spectra[0], offset, size, bits, this.folding[0], source, target, 1.0F, fill);
                }
                this.masks[0][band] = mask;
                this.masks[1][band] = mask;
            }
            balance += allocation.shapeBits[band] + used;
            // Bands with less than one bit per bin aren't good enough as a source
            moveFolding = bits > (size * BIT);
        }
        return decoder.getSeed();
    }

    /**
     * Section 9 of RFC 8251: the second band of hybrid frames is larger than the first one, so the end of the first one gets repeated until there is enough to fold.
     */
    private void extendFirstBand(@NotNull FrameSettings frame, boolean dualStereo) {
        int[] edges = Bands.EDGES;
        int start = frame.startBand;
        int first = (edges[start + 1] - edges[start]) << frame.sizeShift;
        int second = (edges[start + 2] - edges[start + 1]) << frame.sizeShift;
        if (second <= first) return;
        for (int channel = 0; channel < (dualStereo ? 2 : 1); channel++) System.arraycopy(this.folding[channel], (2 * first) - second, this.folding[channel], first, second - first);
    }

    /**
     * The blocks that have any sound in at least one of the bands that belong to a source for folding.
     *
     * @param bandLimit The band that needs the source.
     * @param foldingBand The band behind the source.
     * @param sourceStart The first bin of the source.
     */
    private static int getSourceMask(int @NotNull [] masks, @NotNull FrameSettings frame, int bandLimit, int foldingBand, int sourceStart, int size) {
        int band = foldingBand - 1;
        while ((Bands.EDGES[band] << frame.sizeShift) > sourceStart) band--;
        int mask = 0;
        for (; (band < bandLimit) && ((band < foldingBand) || ((Bands.EDGES[band] << frame.sizeShift) < (sourceStart + size))); band++) mask |= masks[band];
        return mask;
    }

}
