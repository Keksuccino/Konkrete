package de.keksuccino.persephone.media.video.vp8.header;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.decoder.VideoLimits;
import de.keksuccino.persephone.media.video.vp8.Vp8Constants;
import de.keksuccino.persephone.media.video.vp8.Vp8Tables;
import de.keksuccino.persephone.media.video.vpx.BoolDecoder;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Parses the headers of frames (sections 9 and 19.2 of RFC 6386), and keeps everything that they change for later frames. So it has to read the header of every frame, in the order of the video.
 * After an exception, only a key frame can come next, because it sets everything back to the defaults.
 */
public final class FrameHeaderParser {

    private static final int FRAME_TAG_SIZE = 3;
    /** Key frames have a start code and the size of the picture behind the frame tag. */
    private static final int KEY_FRAME_HEADER_SIZE = FRAME_TAG_SIZE + 7;
    private static final int START_CODE = 0x9D012A;
    private static final int PARTITION_SIZE_BYTES = 3;
    private static final int MAX_QUANTIZER_INDEX = 127;
    private static final int MAX_FILTER_LEVEL = 63;

    @NotNull
    private final EntropyProbabilities probabilities = new EntropyProbabilities();
    /** The probabilities for the next frame if the ones of the current frame are only valid for itself. */
    private final EntropyProbabilities savedProbabilities = new EntropyProbabilities();
    private boolean restoreProbabilities;
    @NotNull
    private BoolDecoder decoder = new BoolDecoder();

    private int width;
    private int height;
    /** segment_feature_mode: if the values of the segments replace the ones of the frame. Otherwise, they get added to them. */
    private boolean absoluteSegmentValues;
    private final int[] segmentQuantizers = new int[Vp8Constants.SEGMENTS];
    private final int[] segmentFilterLevels = new int[Vp8Constants.SEGMENTS];
    /** ref_lf_deltas, with the reference frame as index. */
    private final int[] referenceFilterDeltas = new int[Vp8Constants.REFERENCE_FRAMES];
    /** mode_lf_deltas. */
    private final int[] modeFilterDeltas = new int[4];

    /**
     * If the data of a frame starts with the tag of a key frame.
     */
    public static boolean isKeyFrame(byte @NotNull [] data, int offset) {
        return (data[offset] & 1) == 0;
    }

    /**
     * The probabilities of the frame that got parsed last. Only valid until the next one.
     */
    @NotNull
    public EntropyProbabilities getProbabilities() {
        return this.probabilities;
    }

    /**
     * The decoder of the frame that got parsed last. Its next bits are the ones of the first macroblock. Only valid until the next frame.
     */
    @NotNull
    public BoolDecoder getDecoder() {
        return this.decoder;
    }

    /**
     * Like {@link #getDecoder()}, but the caller can keep the decoder.
     *
     * @param replacement The decoder for the next frame.
     */
    @NotNull
    public BoolDecoder exchangeDecoder(@NotNull BoolDecoder replacement) {
        BoolDecoder decoder = this.decoder;
        this.decoder = replacement;
        return decoder;
    }

    @NotNull
    public FrameHeader parse(byte @NotNull [] data, int offset, int size) throws VideoFormatException {
        if (size < FRAME_TAG_SIZE) throw broken("VP8 frame is too short");
        FrameHeader header = new FrameHeader();
        int tag = (data[offset] & 0xFF) | ((data[offset + 1] & 0xFF) << 8) | ((data[offset + 2] & 0xFF) << 16);
        header.keyFrame = isKeyFrame(data, offset);
        header.version = (tag >> 1) & 7;
        header.showFrame = ((tag >> 4) & 1) != 0;
        int firstPartitionSize = tag >> 5;
        int position = offset + FRAME_TAG_SIZE;
        int end = offset + size;
        if (header.keyFrame) {
            this.readSize(data, position, size);
            position = offset + KEY_FRAME_HEADER_SIZE;
        }
        header.width = this.width;
        header.height = this.height;
        header.mbCols = (this.width + 15) >> 4;
        header.mbRows = (this.height + 15) >> 4;
        if (firstPartitionSize > (end - position)) throw broken("VP8 frame is cut off");
        this.decoder.start(data, position, firstPartitionSize);
        this.readFirstPartition(header, data, position + firstPartitionSize, end);
        return header;
    }

    private void readSize(byte[] data, int position, int size) throws VideoFormatException {
        if (size < KEY_FRAME_HEADER_SIZE) throw broken("VP8 key frame is too short");
        if ((((data[position] & 0xFF) << 16) | ((data[position + 1] & 0xFF) << 8) | (data[position + 2] & 0xFF)) != START_CODE) throw broken("VP8 start code is missing");
        // The highest 2 bits tell the player to scale the picture up, which nobody does
        int width = ((data[position + 3] & 0xFF) | ((data[position + 4] & 0xFF) << 8)) & 0x3FFF;
        int height = ((data[position + 5] & 0xFF) | ((data[position + 6] & 0xFF) << 8)) & 0x3FFF;
        if ((width == 0) || (height == 0)) throw broken("VP8 picture is empty");
        VideoLimits.checkSize(width, height, true);
        this.width = width;
        this.height = height;
    }

    private void readFirstPartition(FrameHeader header, byte[] data, int partitionTable, int end) throws VideoFormatException {
        BoolDecoder bits = this.decoder;
        if (header.keyFrame) {
            this.setDefaults();
            // color_space and clamping_type. Both don't matter: color_space only has one value, also for videos with the colors of BT.709, and clamping pixels that don't need it changes nothing
            bits.literal(2);
        } else if (this.restoreProbabilities) {
            this.probabilities.copyFrom(this.savedProbabilities);
        }
        header.segmentationEnabled = bits.flag();
        if (header.segmentationEnabled) this.readSegmentation(bits, header);
        this.readLoopFilter(bits, header);
        readPartitions(header, 1 << bits.literal(2), data, partitionTable, end);
        this.readQuantizers(bits, header);
        this.readReferenceUpdates(bits, header);
        this.readCoefficientProbabilities(bits);
        header.skipEnabled = bits.flag();
        if (header.skipEnabled) header.skipProbability = bits.literal(8);
        if (!header.keyFrame) this.readInterProbabilities(bits, header);
    }

    private void setDefaults() {
        this.probabilities.setDefaults();
        this.absoluteSegmentValues = false;
        Arrays.fill(this.segmentQuantizers, 0);
        Arrays.fill(this.segmentFilterLevels, 0);
        Arrays.fill(this.referenceFilterDeltas, 0);
        Arrays.fill(this.modeFilterDeltas, 0);
    }

    /**
     * Reads update_segmentation (section 9.3).
     */
    private void readSegmentation(BoolDecoder bits, FrameHeader header) {
        header.updateSegmentMap = bits.flag();
        boolean updateData = bits.flag();
        if (updateData) {
            this.absoluteSegmentValues = bits.flag();
            for (int i = 0; i < Vp8Constants.SEGMENTS; i++) this.segmentQuantizers[i] = readOptional(bits, 7, 0);
            for (int i = 0; i < Vp8Constants.SEGMENTS; i++) this.segmentFilterLevels[i] = readOptional(bits, 6, 0);
        }
        if (header.updateSegmentMap) {
            for (int i = 0; i < header.segmentProbabilities.length; i++) header.segmentProbabilities[i] = (byte) (bits.flag() ? bits.literal(8) : 255);
        }
    }

    /**
     * Reads a flag, and a number with its sign if the flag is set.
     *
     * @param other The result if the flag isn't set.
     */
    private static int readOptional(BoolDecoder bits, int size, int other) {
        if (!bits.flag()) return other;
        int value = bits.literal(size);
        return bits.flag() ? -value : value;
    }

    /**
     * Reads the parameters of the loop filter (sections 9.3 and 9.4), and calculates the levels of all kinds of macroblocks.
     */
    private void readLoopFilter(BoolDecoder bits, FrameHeader header) {
        header.simpleFilter = bits.flag();
        header.filterLevel = bits.literal(6);
        header.sharpness = bits.literal(3);
        boolean deltasEnabled = bits.flag();
        if (deltasEnabled && bits.flag()) {
            for (int i = 0; i < this.referenceFilterDeltas.length; i++) this.referenceFilterDeltas[i] = readOptional(bits, 6, this.referenceFilterDeltas[i]);
            for (int i = 0; i < this.modeFilterDeltas.length; i++) this.modeFilterDeltas[i] = readOptional(bits, 6, this.modeFilterDeltas[i]);
        }
        // Segments can't switch the filter on if the frame has it off
        if (header.filterLevel == 0) return;
        for (int segment = 0; segment < Vp8Constants.SEGMENTS; segment++) {
            int segmentLevel = header.filterLevel;
            if (header.segmentationEnabled) segmentLevel = clamp(this.segmentFilterLevels[segment] + (this.absoluteSegmentValues ? 0 : segmentLevel), MAX_FILTER_LEVEL);
            for (int yMode = Vp8Constants.DC_PRED; yMode <= Vp8Constants.SPLIT_MV; yMode++) {
                boolean intra = yMode <= Vp8Constants.B_PRED;
                int first = intra ? Vp8Constants.INTRA_FRAME : Vp8Constants.LAST_FRAME;
                int last = intra ? Vp8Constants.INTRA_FRAME : Vp8Constants.ALTREF_FRAME;
                for (int reference = first; reference <= last; reference++) {
                    int index = FrameHeader.filterLevelIndex(segment, reference, yMode);
                    int level = segmentLevel;
                    if (deltasEnabled) {
                        level += this.referenceFilterDeltas[reference];
                        // Intra macroblocks only have a delta for B_PRED
                        if (yMode >= Vp8Constants.B_PRED) level += this.modeFilterDeltas[index & 3];
                    }
                    header.filterLevels[index] = (byte) clamp(level, MAX_FILTER_LEVEL);
                }
            }
        }
    }

    private static int clamp(int value, int max) {
        return Math.max(0, Math.min(max, value));
    }

    /**
     * Finds the token partitions (section 9.5).
     *
     * @param table Position behind the first partition, where the sizes of all token partitions except for the last one are.
     */
    private static void readPartitions(FrameHeader header, int partitions, byte[] data, int table, int end) throws VideoFormatException {
        header.partitions = partitions;
        int position = table + ((partitions - 1) * PARTITION_SIZE_BYTES);
        for (int i = 0; i < partitions; i++) {
            int left = end - position;
            if (left < 0) throw broken("VP8 frame has missing partitions");
            // The last partition gets the rest of the data. It can be empty if none of its macroblocks has coefficients
            int size = left;
            if (i < (partitions - 1)) {
                int entry = table + (i * PARTITION_SIZE_BYTES);
                size = (data[entry] & 0xFF) | ((data[entry + 1] & 0xFF) << 8) | ((data[entry + 2] & 0xFF) << 16);
                if ((size == 0) || (size > left)) throw broken("VP8 frame has a broken partition");
            }
            header.partitionOffsets[i] = position;
            header.partitionSizes[i] = size;
            position += size;
        }
    }

    /**
     * Reads quant_indices (section 9.6).
     */
    private void readQuantizers(BoolDecoder bits, FrameHeader header) {
        int index = bits.literal(7);
        header.yDcDelta = readOptional(bits, 4, 0);
        header.y2DcDelta = readOptional(bits, 4, 0);
        header.y2AcDelta = readOptional(bits, 4, 0);
        header.uvDcDelta = readOptional(bits, 4, 0);
        header.uvAcDelta = readOptional(bits, 4, 0);
        for (int segment = 0; segment < Vp8Constants.SEGMENTS; segment++) {
            int segmentIndex = index;
            if (header.segmentationEnabled) segmentIndex = this.segmentQuantizers[segment] + (this.absoluteSegmentValues ? 0 : index);
            header.quantizerIndexes[segment] = clamp(segmentIndex, MAX_QUANTIZER_INDEX);
        }
    }

    /**
     * Reads which reference frames get replaced, and if the probabilities stay valid for later frames (sections 9.7, 9.8 and 9.11).
     */
    private void readReferenceUpdates(BoolDecoder bits, FrameHeader header) {
        header.refreshGolden = header.keyFrame || bits.flag();
        header.refreshAltref = header.keyFrame || bits.flag();
        if (!header.keyFrame) {
            if (!header.refreshGolden) header.copyToGolden = toReference(bits.literal(2), Vp8Constants.ALTREF_FRAME);
            if (!header.refreshAltref) header.copyToAltref = toReference(bits.literal(2), Vp8Constants.GOLDEN_FRAME);
            header.signBias[Vp8Constants.GOLDEN_FRAME] = bits.flag();
            header.signBias[Vp8Constants.ALTREF_FRAME] = bits.flag();
        }
        this.restoreProbabilities = !bits.flag();
        if (this.restoreProbabilities) this.savedProbabilities.copyFrom(this.probabilities);
        header.refreshLast = header.keyFrame || bits.flag();
    }

    /**
     * @param copyFlag copy_buffer_to_gf or copy_buffer_to_arf.
     * @param second The reference frame that 2 stands for.
     */
    private static int toReference(int copyFlag, int second) {
        return switch (copyFlag) {
            case 1 -> Vp8Constants.LAST_FRAME;
            case 2 -> second;
            default -> Vp8Constants.INTRA_FRAME;
        };
    }

    /**
     * Reads token_prob_update (section 13.4).
     */
    private void readCoefficientProbabilities(BoolDecoder bits) {
        byte[] probabilities = this.probabilities.coefficients;
        for (int i = 0; i < probabilities.length; i++) {
            if (bits.flag(Vp8Tables.COEFFICIENT_UPDATE_PROBABILITIES[i] & 0xFF)) probabilities[i] = (byte) bits.literal(8);
        }
    }

    /**
     * Reads the probabilities of inter frames (sections 9.10, 16.2 and 17.2).
     */
    private void readInterProbabilities(BoolDecoder bits, FrameHeader header) {
        header.intraProbability = bits.literal(8);
        header.lastProbability = bits.literal(8);
        header.goldenProbability = bits.literal(8);
        readProbabilities(bits, this.probabilities.yModes);
        readProbabilities(bits, this.probabilities.uvModes);
        byte[] probabilities = this.probabilities.motionVectors;
        for (int i = 0; i < probabilities.length; i++) {
            if (!bits.flag(Vp8Tables.MV_UPDATE_PROBABILITIES[i] & 0xFF)) continue;
            // Only 7 bits, and never 0
            int value = bits.literal(7);
            probabilities[i] = (byte) ((value == 0) ? 1 : (value << 1));
        }
    }

    private static void readProbabilities(BoolDecoder bits, byte[] probabilities) {
        if (!bits.flag()) return;
        for (int i = 0; i < probabilities.length; i++) probabilities[i] = (byte) bits.literal(8);
    }

    private static VideoFormatException broken(String message) {
        return new VideoFormatException(VideoFormatException.Problem.BROKEN_DATA, message);
    }

}
