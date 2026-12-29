/**
 * Turns the command stream of AV1 blocks into pixels. {@link SuperblockReconstructor} is the entry point. It reads the stream that the parser wrote
 * ({@link de.keksuccino.persephone.media.video.av1.parse.BlockCommands} has the format), and every block goes through these steps:
 * <ol>
 *     <li><b>Prediction:</b> guesses the pixels of the block, most of the time from other pixels that are already decoded.
 *     <ul>
 *         <li>Intra prediction uses the pixels around the block, or a few colors from the video (a palette). {@link IntraReconstructor} picks the predictor for the mode
 *         of the block, like {@link DirectionalIntraPredictor}.</li>
 *         <li>Inter prediction copies the pixels from reference frames, which are frames that got decoded before. The motion vector of the block tells from where.
 *         {@link InterReconstructor} handles the whole block, and {@link BlockPredictor} gets the pixels from one reference frame. {@link CompoundBlender} and
 *         {@link PixelBlender} mix several predictions.</li>
 *     </ul></li>
 *     <li><b>Residual:</b> the difference between the prediction and the real pixels. The video stores it as coefficients. {@link InverseTransform} turns them back into
 *     pixels and adds them to the prediction.</li>
 * </ol>
 * After that, the blocks go through the loop filters in {@link de.keksuccino.persephone.media.video.av1.filter}.<br><br>
 *
 * These terms appear in all packages of the decoder:
 * <ul>
 *     <li><b>The specification</b> is the "AV1 Bitstream &amp; Decoding Process Specification". All section numbers and names like {@code pAngle} come from it.</li>
 *     <li><b>Planes:</b> the luma plane (Y) has the brightness, and the two chroma planes (U and V, also called Cb and Cr) have the colors with half the width and
 *     height.</li>
 *     <li><b>Superblocks</b> have 64x64 or 128x128 luma pixels. They are split into <b>blocks</b> with their own prediction, and blocks are split into <b>transform
 *     blocks</b> with their own coefficients.</li>
 *     <li><b>miRow and miCol</b> are positions in units of 4 luma pixels. Variables like {@code x4} and {@code width4} also count in units of 4 pixels, but for chroma
 *     that's 4 chroma pixels.</li>
 *     <li><b>Skip</b> means that a block has no coefficients, so its prediction is already the result.</li>
 * </ul>
 * Most classes calculate several pixels at once by packing them into a {@code long}. The parts of the {@code long} are called lanes, and there are three formats:
 * {@link PixelLanes} for inter prediction, {@link de.keksuccino.persephone.media.video.decoder.pixel.IntraLanes} for intra prediction and
 * {@link de.keksuccino.persephone.media.video.decoder.pixel.Lanes} for the transforms.<br><br>
 *
 * Only for the decoder, everything in here can change at any time.
 */
@ApiStatus.Internal
package de.keksuccino.persephone.media.video.av1.recon;

import org.jetbrains.annotations.ApiStatus;
