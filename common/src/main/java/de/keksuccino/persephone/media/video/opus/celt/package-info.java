/**
 * The CELT part of Opus (RFC 6716, section 4.3), which is made for music. Only for the Opus decoder, everything in here can change at any time. {@link CeltDecoder} is the only class that others need,
 * and its docs show the order of all steps.<br><br>
 *
 * A frame doesn't have samples, but their spectrum: how strong every frequency is. The spectrum is split into bands. For every band, the frame has its exact loudness and a rough picture of what is in
 * it. All classes use these words:
 * <ul>
 *     <li><b>Bin:</b> one frequency of the spectrum.</li>
 *     <li><b>Band:</b> a group of neighboring bins. There are 21, and higher ones have more bins, see {@link Bands}.</li>
 *     <li><b>Size shift:</b> stands for the length of a frame, which is always 120 samples multiplied with 2 to the power of this.</li>
 *     <li><b>Energy:</b> how loud a band is, see {@link EnergyEnvelope}.</li>
 *     <li><b>Shape:</b> what is in a band, without its loudness. It's a vector with one value for every bin and the length 1, see {@link BandDecoder}. A spectrum with such bands is called normalized.
 *     At the end, every shape gets multiplied with the energy of its band.</li>
 *     <li><b>Pulses:</b> shapes are stored as lists of small integers. The sum of their absolute values is the number of pulses, and more pulses give a more exact shape, see
 *     {@link PulseCodebook}.</li>
 *     <li><b>Folding:</b> a band without enough bits for pulses copies the shape of a lower band, because an empty band would sound worse.</li>
 *     <li><b>Transient:</b> a frame with a sudden sound. It's split into blocks of 120 samples, which all have their own spectrum, see {@link FrameSettings}.</li>
 *     <li><b>Mid and side:</b> what both channels have in common, and the difference between them. The left channel is mid minus side, the right one is mid plus side, see {@link UnitVectors}.</li>
 *     <li><b>Intensity:</b> from the intensity band on, both channels have the same shape, and only their energies are different, see {@link BitAllocation}.</li>
 * </ul>
 *
 * The range coder can use less than one bit for a value, so most classes count in eighths of a bit.<br><br>
 *
 * <b>Everything that decides about the number of bits has to give exactly the same results as in the encoder.</b> The meaning of all later values depends on it. So a single rounding that is different
 * makes the rest of the frame unreadable, without any exception. That's why {@link BitAllocation} and {@link BandSplit} calculate with integers. Calculations with the sound itself can use floats,
 * because tiny differences can't be heard there.
 */
@ApiStatus.Internal
package de.keksuccino.persephone.media.video.opus.celt;

import org.jetbrains.annotations.ApiStatus;
