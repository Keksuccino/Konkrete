/**
 * Reads the symbols of AV1 tiles. Only for the decoder, everything in here can change at any time.
 *
 * <p>Nearly everything in a tile is stored as symbols. A symbol is the number of one choice out of a fixed list, for example 0 to 12 for the prediction mode of a block.
 * Likely symbols take up less space in the video than unlikely ones, often less than one bit. For that, the decoder has to know how likely every symbol is:</p>
 * <ul>
 *     <li><b>CDF</b> (cumulative distribution function): the table with the probabilities of all symbols that a value can have. It adapts: after every symbol, the one that
 *     got read becomes a bit more likely.</li>
 *     <li><b>Context</b>: most values have several CDFs, and the context is the number of the one that has to be used. It gets calculated from everything that is known
 *     already, like the modes of the blocks above and on the left. Neighbors are often similar, so this makes the probabilities a lot better.</li>
 *     <li><b>Coefficients</b>: the numbers that the difference between the prediction and the real pixels is stored as. Reading them takes most of the time of the parser, so
 *     they have their own class.</li>
 * </ul>
 *
 * <p>There is nothing between the symbols that could show a mistake. A wrong context, a wrong CDF or a skipped symbol causes no error, but everything after it in the tile is
 * wrong.</p>
 *
 * <p>The classes:</p>
 * <ul>
 *     <li>{@link RangeDecoder} is the entry point. It reads the symbols of a tile.</li>
 *     <li>{@link CdfContext} has all CDFs of a tile or a frame, {@link Cdfs} knows where every one of them is, and {@link DefaultCdfs} has the values that they start
 *     with.</li>
 *     <li>{@link CoefficientReader} is a faster way to read the coefficients, in the order of {@link ScanTables}.</li>
 * </ul>
 *
 * <p>The {@link de.keksuccino.persephone.media.video.av1.parse parser} decides which symbol comes next and what it means. Its package explains tiles and blocks.</p>
 */
@ApiStatus.Internal
package de.keksuccino.persephone.media.video.av1.entropy;

import org.jetbrains.annotations.ApiStatus;
