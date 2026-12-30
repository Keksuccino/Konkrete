/**
 * Turns the command stream of VP9 blocks ({@link de.keksuccino.persephone.media.video.vp9.parse.BlockCommands}) into pixels. The {@link de.keksuccino.persephone.media.video.vp9 main package} explains
 * the terms. Only for the decoder, everything in here can change at any time.<br><br>
 *
 * The reconstructors decide which pixels belong to a block, and the classes behind {@code IntraKernels}, {@code InterKernels} and {@code ResidualKernels} calculate them.
 * {@link de.keksuccino.persephone.media.video.vp9.recon.ReconstructionContext} picks the right ones for the bit depth.
 */
@ApiStatus.Internal
package de.keksuccino.persephone.media.video.vp9.recon;

import org.jetbrains.annotations.ApiStatus;
