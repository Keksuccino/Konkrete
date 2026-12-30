package de.keksuccino.persephone.media.video.mp3;

import org.jetbrains.annotations.NotNull;

/**
 * How the lines of a granule are split into bands, for one sample rate and one kind of blocks. The bands are in the order in which the frame stores them. With short blocks, there are always three
 * bands behind each other that have the same frequencies, one for each of the three blocks in the order of their time.<br><br>
 *
 * Stored lines have the order of the bands. The spectrums that the decoder works with have another one for short blocks: the three lines with the same frequency are next to each other, because the
 * {@link HybridFilterbank} needs 6 lines of every block for a subband. See {@link #getFirstLine(int)}.
 */
final class BandLayout {

    static final int LONG_BANDS = 22;
    static final int SHORT_BANDS = 13;
    /** Without short blocks there are 22 bands, and with them three times 13. */
    static final int MAX_BANDS = 3 * SHORT_BANDS;

    /** How many of the first bands belong to a long block. All others belong to short ones. */
    final int longBands;
    /** Number of all bands. */
    final int count;
    /** The first line of every band in the order of the frame, and behind the last band the number of all lines. */
    final int[] starts;
    /** Which one of the three short blocks a band belongs to, 0 to 2. It's 0 for long blocks. */
    final int[] blocks;

    /**
     * @param longStarts The first line of all long bands.
     * @param longBands How many of them get used, starting with the first one.
     * @param shortStarts The first line of all short bands, with the lines of only one block.
     * @param firstShortBand Which one follows after the long bands. Together, both have to give all lines without a gap.
     */
    BandLayout(int @NotNull [] longStarts, int longBands, int @NotNull [] shortStarts, int firstShortBand) {
        this.longBands = longBands;
        this.count = longBands + (3 * (shortStarts.length - firstShortBand));
        this.starts = new int[this.count + 1];
        this.blocks = new int[this.count];
        System.arraycopy(longStarts, 0, this.starts, 0, longBands);
        int index = longBands;
        for (int band = firstShortBand; band < shortStarts.length; band++) {
            int end = ((band + 1) < shortStarts.length) ? shortStarts[band + 1] : (FrameDecoder.GRANULE_SAMPLES / 3);
            for (int block = 0; block < 3; block++) {
                this.starts[index] = (3 * shortStarts[band]) + (block * (end - shortStarts[band]));
                this.blocks[index++] = block;
            }
        }
        this.starts[this.count] = FrameDecoder.GRANULE_SAMPLES;
    }

    boolean isShort(int band) {
        return band >= this.longBands;
    }

    /**
     * Where the band starts in a spectrum of the decoder. The next lines of the band follow with a distance of 1 for long blocks and 3 for short ones.
     */
    int getFirstLine(int band) {
        int block = this.blocks[band];
        return this.starts[band - block] + block;
    }

    /**
     * Number of lines of the band.
     */
    int getLines(int band) {
        return this.starts[band + 1] - this.starts[band];
    }

}
