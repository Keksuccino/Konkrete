/**
 * Adds film grain to finished pictures. {@link de.keksuccino.persephone.media.video.decoder.grain.FilmGrainSynthesizer} is the entry point and explains what it's for. It works like this:
 * <ol>
 *     <li>{@link de.keksuccino.persephone.media.video.decoder.grain.GrainTemplate} creates a small area of random noise for every plane.</li>
 *     <li>{@link de.keksuccino.persephone.media.video.decoder.grain.NoiseRows} cuts random blocks out of it until they cover the whole picture.</li>
 *     <li>{@link de.keksuccino.persephone.media.video.decoder.grain.GrainStrength} knows how strong the noise is, because that depends on how bright a pixel is.</li>
 *     <li>{@link de.keksuccino.persephone.media.video.decoder.grain.GrainKernels} do all calculations with pixels, with one implementation for one byte per pixel and one for two.</li>
 * </ol>
 * The result has to be exactly the same as the one of every other decoder. Only for the decoders and the player, everything in here can change at any time.
 */
@ApiStatus.Internal
package de.keksuccino.persephone.media.video.decoder.grain;

import org.jetbrains.annotations.ApiStatus;
