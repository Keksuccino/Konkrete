/**
 * The SILK part of Opus (RFC 6716, section 4.2), which is made for speech. Only for the Opus decoder, everything in here can change at any time. {@link SilkDecoder} is the only class that others
 * need.<br><br>
 *
 * A voice starts as a simple sound in the throat, and the mouth shapes it. SILK stores speech the same way: a frame has a simple signal, and filters that turn it into the voice. They predict every
 * sample from the ones before it. All classes use these words:
 * <ul>
 *     <li><b>Excitation:</b> the simple signal, stored as a small number of pulses, see {@link Excitation}.</li>
 *     <li><b>Short-term prediction (LPC):</b> predicts every sample from the 10 or 16 samples before it. That gives the sound its spectrum, see {@link SignalSynthesis}.</li>
 *     <li><b>LSFs (line spectral frequencies):</b> the form in which a frame has the filter of the short-term prediction, see {@link LineSpectrumCodebook}. {@link PredictionFilter} converts
 *     them.</li>
 *     <li><b>Long-term prediction (LTP):</b> repeats what came one period before, because sounds like an "a" consist of many similar periods, see {@link SignalSynthesis}.</li>
 *     <li><b>Pitch lag:</b> the length of such a period in samples, 2 to 18 ms.</li>
 *     <li><b>Residual:</b> the input of the short-term prediction, so the excitation together with the long-term prediction.</li>
 *     <li><b>Subframe:</b> 5 ms of a frame. Each has its own gain (loudness) and pitch lag.</li>
 *     <li><b>Signal type:</b> inactive (nobody speaks), unvoiced (like an "s") or voiced (like an "a"), see {@link FrameParameters}. Only voiced frames have a long-term prediction.</li>
 *     <li><b>VAD flag:</b> tells that the encoder heard a voice in a frame (voice activity detection).</li>
 *     <li><b>LBRR:</b> redundant copies of older frames, for the case that a packet gets lost. They get skipped.</li>
 *     <li><b>DTX:</b> the encoder leaves out frames while nobody speaks, and {@link Concealment} fills these gaps.</li>
 *     <li><b>Mid and side:</b> what both channels have in common, and the difference between them. The left channel is mid plus side, the right one is mid minus side, see {@link StereoUnmixer}. In
 *     CELT, it's the other way around.</li>
 *     <li><b>Q14, Q16 and so on:</b> an integer with that many fractional bits, see {@link FixedPoint}.</li>
 * </ul>
 *
 * <b>The integer calculations have to round exactly like the encoder does.</b> Every sample gets predicted from the ones before it, so even tiny differences add up over time. Only {@link Concealment}
 * and {@link Resampler} don't need that, because the specification leaves their methods open.
 */
@ApiStatus.Internal
package de.keksuccino.persephone.media.video.opus.silk;

import org.jetbrains.annotations.ApiStatus;
