/**
 * The loop filters of AV1. They repair what the compression did to a frame, after its blocks got reconstructed. "Loop" means that later frames use the filtered frame as
 * reference, so a mistake in here also shows up in all frames that get predicted from it. The filters run in this order:
 * <ol>
 *     <li>Deblocking ({@link DeblockFilter}) smooths the edges between blocks, which would be visible as a grid.</li>
 *     <li>CDEF ({@link CdefFilter}) removes the noise that the compression leaves around sharp edges.</li>
 *     <li>Super resolution ({@link SuperResolution}) stretches frames that got coded with a smaller width. It doesn't repair anything, but it has to happen at this
 *     point.</li>
 *     <li>Loop restoration ({@link LoopRestoration}) brings the pixels closer to the original video, with filters that the encoder picked for every area of the
 *     frame.</li>
 * </ol>
 * All of them are optional, the frame header tells which ones a frame uses. {@link DeblockInfo}, {@link CdefInfo} and {@link RestorationInfo} have the information about
 * the blocks and areas of a frame that the filters need. They get filled while the frame gets parsed and reconstructed.<br><br>
 *
 * <b>Stripes:</b> Everything after deblocking works with stripes, so several threads can filter the same frame. A stripe is as wide as the frame and 64 luma rows high.
 * The first one ends 8 rows earlier, so the borders between stripes are always 8 rows above the ones between blocks of 64x64 pixels. That's because the last rows of a
 * block still change when the edge to the block below gets deblocked. {@link de.keksuccino.persephone.media.video.av1.frame.DecodingFrame#stripes} has the exact
 * numbers.<br>
 * The filters also read the rows above and below their stripe, but the neighbor stripes may already have changed them. That's why {@link StripeBoundaries} saves these
 * rows first.<br><br>
 *
 * <b>Pixels with one or two bytes:</b> the classes that find blocks, edges and rows don't care how large a pixel is. All calculations with pixels are behind interfaces instead, the kernels:
 * {@link EdgeKernels}, {@link UpscaleKernels} and {@link RestorationKernels}.
 * There is one implementation per size of a pixel. The ones with "Byte" in their name are for 8-bit video, and the ones with "Short" are for 10 and 12 bits. {@link SelfGuidedFilter} belongs to
 * 8-bit video, and {@link WienerFilter} is the same for all bit depths.<br>
 * CDEF is different. It mostly calculates with the differences between pixels, which always have 8 bits, so there is only one class for {@link CdefKernels}. The classes that load and write its pixels have "Byte"
 * or "Short" in their names, and all other classes with "Cdef" in their names are for all bit depths.<br><br>
 *
 * The package docs of {@link de.keksuccino.persephone.media.video.av1.recon} explain the basic terms, like planes, skip and the units of positions.<br>
 * Only for the decoder, everything in here can change at any time.
 */
@ApiStatus.Internal
package de.keksuccino.persephone.media.video.av1.filter;

import org.jetbrains.annotations.ApiStatus;
