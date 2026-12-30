package de.keksuccino.persephone.media.video.vp9.recon;

import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import de.keksuccino.persephone.media.video.decoder.job.RowCommands;
import de.keksuccino.persephone.media.video.vp9.frame.DecodingFrame;
import de.keksuccino.persephone.media.video.vp9.frame.Vp9Frame;
import de.keksuccino.persephone.media.video.vp9.parse.BlockCommands;
import org.jetbrains.annotations.NotNull;

/**
 * Turns the command stream of a superblock into pixels, and tells the loop filter about its blocks.
 */
public final class SuperblockReconstructor {

    /** Size of a superblock in units of 8 luma pixels. */
    private static final int SUPERBLOCK_SIZE_8 = 8;

    private SuperblockReconstructor() {
    }

    /**
     * Reconstructs one superblock. The superblocks above and on the left have to be reconstructed already, and the reference frames need as many finished rows as {@link RowCommands#requiredRows}
     * says.<br><br>
     *
     * Also saves the last row of pixels in {@link DecodingFrame#bottomLines}, before the loop filter changes it.
     *
     * @param context {@link ReconstructionContext#startRow} has to be called for the row, and the public fields have to be set for the superblock.
     * @param superblock Number of the superblock in the commands, so 0 is the first one of the tile column and not of the picture.
     */
    public static void reconstruct(@NotNull ReconstructionContext context, @NotNull RowCommands commands, int superblock) {
        DecodingFrame frame = context.frame;
        boolean filtered = frame.loopFilter.isEnabled();
        if (filtered) frame.loopFilter.startSuperblock(context.superblockMiRow / SUPERBLOCK_SIZE_8, context.superblockMiCol / SUPERBLOCK_SIZE_8);
        int[] data = commands.data;
        int position = commands.superblockStarts[superblock];
        int end = commands.superblockStarts[superblock + 1];
        while (position < end) {
            position = reconstructBlock(context, frame, filtered, data, position);
        }
        saveBottomLine(frame, context.superblockMiRow, context.superblockMiCol);
    }

    private static int reconstructBlock(ReconstructionContext context, DecodingFrame frame, boolean filtered, int[] data, int position) {
        int header = data[position];
        int miRow = data[position + 1] >>> 16;
        int miCol = data[position + 1] & 0xFFFF;
        boolean inter = (header & BlockCommands.HEADER_INTER) != 0;
        boolean skip = (header & BlockCommands.HEADER_SKIP) != 0;
        position += 2;
        if (filtered) {
            int level = (header >> BlockCommands.HEADER_FILTER_LEVEL_SHIFT) & 63;
            frame.loopFilter.addBlock(miRow, miCol, header & BlockCommands.HEADER_SIZE_MASK, (header >> BlockCommands.HEADER_TX_SIZE_SHIFT) & 3, (header >> BlockCommands.HEADER_CHROMA_TX_SIZE_SHIFT) & 3, level, inter && skip);
        }
        if (!inter) return context.intra.reconstruct(context, data, position, header, miRow, miCol);
        position = context.inter.predict(context, data, position, header, miRow, miCol);
        return skip ? position : addResidual(context, data, position, miRow, miCol);
    }

    private static int addResidual(ReconstructionContext context, int[] data, int position, int miRow, int miCol) {
        Vp9Frame picture = context.picture;
        boolean lossless = context.frame.header.lossless;
        int pixelShift = context.pixelShift;
        int count = data[position++];
        for (int i = 0; i < count; i++) {
            int command = data[position++];
            int coefficients = command & BlockCommands.TX_COUNT_MASK;
            int plane = (command >> BlockCommands.TX_PLANE_SHIFT) & 3;
            // 8 luma pixels are 2 or 1 units of 4 pixels
            int x4 = (miCol << ((plane == 0) ? 1 : context.chromaUnitShiftX)) + ((command >> BlockCommands.TX_X_SHIFT) & 15);
            int y4 = (miRow << ((plane == 0) ? 1 : context.chromaUnitShiftY)) + ((command >> BlockCommands.TX_Y_SHIFT) & 15);
            int stride = picture.strides[plane];
            int offset = Vp9Frame.ORIGIN + (y4 * 4 * stride) + ((x4 * 4) << pixelShift);
            context.residual.add(data, position, coefficients, (command >> BlockCommands.TX_SIZE_SHIFT) & 3, (command >> BlockCommands.TX_TYPE_SHIFT) & 3, lossless, picture.planes[plane], offset, stride);
            position += coefficients;
        }
        return position;
    }

    /**
     * Copies the last row of pixels of a superblock, see {@link DecodingFrame#bottomLines}.
     */
    private static void saveBottomLine(DecodingFrame frame, int miRow, int miCol) {
        int row = miRow / SUPERBLOCK_SIZE_8;
        if ((row + 1) >= frame.header.sb64Rows) return;
        Vp9Frame picture = frame.picture;
        PixelFormat format = picture.format;
        for (int plane = 0; plane < picture.numPlanes; plane++) {
            int height = 64 >> format.shiftY(plane);
            int bytes = (64 >> format.shiftX(plane)) << format.pixelShift();
            int x = (miCol / SUPERBLOCK_SIZE_8) * bytes;
            int source = Vp9Frame.ORIGIN + ((((row + 1) * height) - 1) * picture.strides[plane]) + x;
            System.arraycopy(picture.planes[plane], source, frame.bottomLines[plane], frame.bottomLineOffset(plane, row) + x, bytes);
        }
    }

}
