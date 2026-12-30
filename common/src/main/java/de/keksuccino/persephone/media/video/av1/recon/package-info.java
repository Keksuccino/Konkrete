/**
 * Turns the command stream of AV1 blocks into pixels. {@link SuperblockReconstructor} is the entry point. It reads the stream that the parser wrote
 * ({@link de.keksuccino.persephone.media.video.av1.parse.BlockCommands} has the format), and every block goes through these steps:
 * <ol>
 *     <li><b>Prediction:</b> guesses the pixels of the block, most of the time from other pixels that are already decoded.
 *     <ul>
 *         <li>Intra prediction uses the pixels around the block, or a few colors from the video (a palette). {@link IntraReconstructor} finds these pixels and
 *         picks the prediction for the mode of the block.</li>
 *         <li>Inter prediction copies the pixels from reference frames, which are frames that got decoded before. The motion vector of the block tells from where.
 *         {@link InterReconstructor} handles the whole block, and {@link BlockPredictor} gets the pixels from one reference frame. Blocks can also mix several
 *         predictions.</li>
 *     </ul></li>
 *     <li><b>Residual:</b> the difference between the prediction and the real pixels. The video stores it as coefficients. An inverse transform turns them back into
 *     pixels, which get added to the prediction.</li>
 * </ol>
 * After that, the blocks go through the loop filters in {@link de.keksuccino.persephone.media.video.av1.filter}.<br><br>
 *
 * <b>Pixels with one or two bytes:</b> the classes that find blocks, edges and rows don't care how large a pixel is. All calculations with pixels are behind interfaces instead, the kernels:
 * {@link IntraKernels}, {@link InterKernels} and {@link ResidualKernels}.
 * There is one implementation per size of a pixel. The ones with "Byte" in their name are for 8-bit video, and the ones with "Short" are for 10 and 12 bits. Some classes without these words calculate with pixels
 * too, like {@link SmoothIntraPredictor}. They belong to 8-bit video, except for {@link DirectionalIntraPredictor}, {@link IntraEdge}, {@link InverseTransform} and the other classes for inverse transforms, which
 * have everything that's the same for all bit depths.<br><br>
 *
 * These terms appear in all packages of the decoder:
 * <ul>
 *     <li><b>The specification</b> is the "AV1 Bitstream &amp; Decoding Process Specification". All section numbers and names like {@code pAngle} come from it.</li>
 *     <li><b>Planes:</b> the luma plane (Y) has the brightness, and the two chroma planes (U and V, also called Cb and Cr) have the colors. Most videos
 *     only have half the width and height there (4:2:0). With 4:2:2 it's only half the width, and with 4:4:4 all planes have the same size. Variables like {@code shiftX} and {@code chromaShiftY}
 *     are 1 if a plane has half the width or height of the luma plane, otherwise 0.</li>
 *     <li><b>Superblocks</b> have 64x64 or 128x128 luma pixels. They are split into <b>blocks</b> with their own prediction, and blocks are split into <b>transform
 *     blocks</b> with their own coefficients.</li>
 *     <li><b>miRow and miCol</b> are positions in units of 4 luma pixels. Variables like {@code x4} and {@code width4} also count in units of 4 pixels, but for chroma
 *     that's 4 chroma pixels.</li>
 *     <li><b>Skip</b> means that a block has no coefficients, so its prediction is already the result.</li>
 * </ul>
 * Most kernels calculate several pixels at once by packing them into a {@code long}. The parts of the {@code long} are called lanes, and there are several formats:
 * <ul>
 *     <li><b>8 bits:</b> {@link PixelLanes} for inter prediction, and {@link de.keksuccino.persephone.media.video.decoder.pixel.IntraLanes} for intra prediction.</li>
 *     <li><b>10 and 12 bits:</b> {@link ShortPixelLanes} for inter prediction, and {@link de.keksuccino.persephone.media.video.decoder.pixel.ShortLanes} for intra prediction and for adding residuals.</li>
 *     <li><b>All bit depths:</b> {@link de.keksuccino.persephone.media.video.decoder.pixel.Lanes} for the transforms.</li>
 * </ul>
 *
 * Only for the decoder, everything in here can change at any time.
 */
@ApiStatus.Internal
package de.keksuccino.persephone.media.video.av1.recon;

import org.jetbrains.annotations.ApiStatus;
