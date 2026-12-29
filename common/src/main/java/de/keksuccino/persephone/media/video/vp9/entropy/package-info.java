/**
 * The probabilities of VP9 and their adaptation, and the reader for coefficients. The {@code parse} package reads all other symbols, with the probabilities from here. Only for the decoder, everything
 * in here can change at any time.<br><br>
 *
 * The data of VP9 is a long list of yes/no decisions that all have a probability. The more likely the real value is, the fewer bits it needs.
 * {@link de.keksuccino.persephone.media.video.vpx.BoolDecoder} reads them. The {@link de.keksuccino.persephone.media.video.vp9 main package} explains the terms about blocks and frames, these are the
 * ones for this package:
 * <dl>
 *     <dt>Symbol</dt>
 *     <dd>A value in the data, like a mode or a flag. It's made of one or more decisions, see {@link SymbolTrees}.</dd>
 *     <dt>Probability</dt>
 *     <dd>How likely a decision is 0, from 1 to 255 of 256.</dd>
 *     <dt>Context</dt>
 *     <dd>A number that picks one of several probabilities for the same decision. It mostly comes from the blocks above and on the left.</dd>
 *     <dt>Adaptation</dt>
 *     <dd>After a frame, the probabilities move towards what it really contained, so the next frames need fewer bits.</dd>
 *     <dt>Frame context</dt>
 *     <dd>Has nothing to do with the contexts above. It's one of 4 saved sets with all probabilities. Every frame starts with one of them, and can replace it at the end.</dd>
 * </dl>
 *
 * {@link Probabilities} has the layout of the arrays. {@link ProbabilityContext} is a saved set, and {@link FrameProbabilities} is the one that the current frame uses. {@link SymbolCounts} counts
 * what the frame contains, and {@link ProbabilityAdaptation} calculates the new set from that.
 */
@ApiStatus.Internal
package de.keksuccino.persephone.media.video.vp9.entropy;

import org.jetbrains.annotations.ApiStatus;
