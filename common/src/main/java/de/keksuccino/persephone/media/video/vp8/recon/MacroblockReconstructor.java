package de.keksuccino.persephone.media.video.vp8.recon;

import de.keksuccino.persephone.media.video.decoder.job.RowCommands;
import de.keksuccino.persephone.media.video.vp8.Vp8Constants;
import de.keksuccino.persephone.media.video.vp8.frame.DecodingFrame;
import de.keksuccino.persephone.media.video.vp8.frame.Vp8Frame;
import de.keksuccino.persephone.media.video.vp8.parse.MacroblockCommands;
import org.jetbrains.annotations.NotNull;

/**
 * Turns the command stream of macroblocks into pixels.
 */
public final class MacroblockReconstructor {

    private MacroblockReconstructor() {
    }

    /**
     * Reconstructs a group of {@link DecodingFrame#GROUP_SIZE} macroblocks, without the loop filter.
     *
     * @param group Number of the group in the row.
     */
    public static void reconstruct(@NotNull ReconstructionContext context, @NotNull RowCommands commands, int mbRow, int group) {
        DecodingFrame frame = context.frame;
        int[] data = commands.data;
        int position = commands.superblockStarts[group];
        int firstCol = group << DecodingFrame.GROUP_SHIFT;
        int endCol = Math.min(frame.header.mbCols, firstCol + DecodingFrame.GROUP_SIZE);
        for (int mbCol = firstCol; mbCol < endCol; mbCol++) {
            position = reconstructMacroblock(context, data, position, mbRow, mbCol);
        }
        if ((mbRow + 1) < frame.header.mbRows) saveBottomLine(frame, mbRow, firstCol, endCol);
    }

    /**
     * @param position Index of the first int of the macroblock.
     * @return Index of the first int after it.
     */
    private static int reconstructMacroblock(ReconstructionContext context, int[] data, int position, int mbRow, int mbCol) {
        int header = data[position++];
        int mode = header & MacroblockCommands.HEADER_MODE_MASK;
        boolean hasCoefficients = (header & MacroblockCommands.HEADER_COEFFICIENTS) != 0;
        if (mode == Vp8Constants.B_PRED) {
            // The subblocks need the finished pixels of each other, so this also adds their residual
            position = SubblockReconstructor.reconstruct(context, data, position, hasCoefficients, mbRow, mbCol);
            IntraPredictor.predictChroma(context, (header >> MacroblockCommands.HEADER_CHROMA_MODE_SHIFT) & 3, mbRow, mbCol);
            return hasCoefficients ? context.residual.addChroma(data, position, context.picture, mbRow, mbCol) : position;
        }
        if (mode < Vp8Constants.B_PRED) {
            IntraPredictor.predictLuma(context, mode, mbRow, mbCol);
            IntraPredictor.predictChroma(context, (header >> MacroblockCommands.HEADER_CHROMA_MODE_SHIFT) & 3, mbRow, mbCol);
        } else {
            position = context.inter.predict(context.frame, data, position, mode, (header >> MacroblockCommands.HEADER_REFERENCE_SHIFT) & 3, mbRow, mbCol);
        }
        return hasCoefficients ? context.residual.add(data, position, context.picture, mbRow, mbCol) : position;
    }

    /**
     * Copies the last rows of pixels of some macroblocks, see {@link DecodingFrame#aboveLines}.
     */
    private static void saveBottomLine(DecodingFrame frame, int mbRow, int firstCol, int endCol) {
        Vp8Frame picture = frame.picture;
        for (int plane = 0; plane < 3; plane++) {
            int shift = (plane == 0) ? 4 : 3;
            int source = Vp8Frame.ORIGIN + ((((mbRow + 1) << shift) - 1) * picture.strides[plane]) + (firstCol << shift);
            int target = frame.aboveOffset(plane, mbRow + 1) + (firstCol << shift);
            int length = (endCol - firstCol) << shift;
            byte[] lines = frame.aboveLines[plane];
            System.arraycopy(picture.planes[plane], source, lines, target, length);
            if ((plane == 0) && (endCol == frame.header.mbCols)) {
                // The subblocks at the right edge of the frame use these pixels as the ones above and to the right
                for (int i = 0; i < 4; i++) lines[target + length + i] = lines[target + length - 1];
            }
        }
    }

}
