/**
 * Adds film grain to finished AV1 pictures. {@link FilmGrainSynthesizer} is the entry point and explains what it's for. It works like this:
 * <ol>
 *     <li>{@link GrainTemplate} creates a small area of random noise for every plane.</li>
 *     <li>{@link NoiseTable} knows how strong the noise is, because that depends on how bright a pixel is.</li>
 *     <li>{@link GrainRows} cuts random blocks out of the noise until they cover the whole picture, and {@link LumaGrain} and {@link ChromaGrain} add them to the
 *     pixels.</li>
 * </ol>
 * Only for the decoder, everything in here can change at any time.
 */
@ApiStatus.Internal
package de.keksuccino.persephone.media.video.av1.grain;

import org.jetbrains.annotations.ApiStatus;
