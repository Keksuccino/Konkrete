/**
 * The audio codecs AC-3 and E-AC-3. All section and table numbers in here belong to the specification ETSI TS 102 366 (V1.4.1), which is the same standard as ATSC A/52. Its annex E describes E-AC-3, the
 * extended version of AC-3. {@link de.keksuccino.persephone.media.video.AudioDecoders} creates the decoder, and {@link Ac3Packets} has what containers need to know about packets without decoding
 * them.<br><br>
 *
 * A frame can be decoded without the ones before it. It doesn't have samples, but their spectrum: how strong every frequency is. All classes use these words:
 * <ul>
 *     <li><b>Block:</b> 256 new samples. Every frame of AC-3 has 6 of them. They only have what is different from the block before.</li>
 *     <li><b>Bin:</b> one of the 256 values of a spectrum. It consists of an <b>exponent</b>, which tells roughly how loud it is, and a <b>mantissa</b> with the exact value. It's the mantissa divided
 *     by 2 to the power of the exponent.</li>
 *     <li><b>Quantizer:</b> how precise a mantissa is, and so how many bits it has. The ear hears some bins better than others, and {@link BitAllocation} calculates that from the exponents.</li>
 *     <li><b>Coupling:</b> several channels can share one spectrum for their high frequencies, see {@link Coupling}.</li>
 *     <li><b>Rematrixing:</b> stereo sound can be stored as the sum and the difference of both channels. That needs fewer bits if they are similar.</li>
 *     <li><b>Low frequency channel (LFE):</b> the ".1" of 5.1 sound. It only has 7 bins.</li>
 * </ul>
 *
 * E-AC-3 has the same blocks, and additionally:
 * <ul>
 *     <li>Settings for the whole frame, so that the blocks need fewer bits, and frames with 1, 2 or 3 blocks, see {@link FrameSettings}.</li>
 *     <li>High frequencies that the decoder makes from lower ones, see {@link SpectralExtension}.</li>
 *     <li>A second transform for steady sound, see {@link HybridTransform}.</li>
 *     <li>Less noise in front of sudden sounds, see {@link TransientRepair}.</li>
 *     <li>More channels and more programs in additional frames. The decoder doesn't need them, see {@link Ac3Packets}.</li>
 * </ul>
 *
 * {@link Ac3Decoder} does this with every frame:
 * <ol>
 *     <li>It checks the checksum.</li>
 *     <li>{@link FrameReader} reads the {@link FrameHeader}, which tells the channels, the {@link FrameSettings}, and then all blocks: first the settings and exponents of all channels, then their
 *     mantissas with {@link MantissaReader} or {@link HybridTransform}.</li>
 *     <li>{@link FrameSynthesis} goes through the frame channel by channel. It undoes the second transform, the coupling and the rematrixing, and makes the extended frequencies. Then,
 *     {@link BlockSynthesis} turns the finished spectrums into samples, and overlaps them with the ones of the block before.</li>
 *     <li>{@link TransientRepair} removes the noise in front of sudden sounds.</li>
 *     <li>The {@link de.keksuccino.persephone.media.video.audio.ChannelMixer} mixes the channels to stereo.</li>
 * </ol>
 *
 * Frames also tell how loud speech is on average ("dialnorm"), so that players can play everything with the same volume. This decoder ignores it: all videos sound as loud as they are in the file, no
 * matter which codec they use.<br><br>
 *
 * <b>Legal rules:</b> the formats are free to use, but there are still patents on some clever ways to decode them. So these things must stay like they are:
 * <ul>
 *     <li>Every channel gets decoded completely before the mixing, see {@link Ac3Decoder}.</li>
 *     <li>The whole frame gets read first, and then finished channel by channel, see {@link FrameSynthesis}.</li>
 *     <li>Enhanced coupling isn't supported, see {@link Coupling}. The same goes for the additional 3D sound (objects) that some files with E-AC-3 have. It gets skipped, and the normal surround sound
 *     plays.</li>
 *     <li>Coupled channels only get noise in bins without a mantissa. There is no additional noise to make them sound more different.</li>
 *     <li>The loudness of speech (dialnorm) never changes the volume.</li>
 *     <li>The mixer never fades between mix levels, see {@link de.keksuccino.persephone.media.video.audio.ChannelMixer#setLevels}.</li>
 *     <li>The formats always get called AC-3 and E-AC-3. Their other names are trademarks.</li>
 * </ul>
 *
 * <b>Comparing with other decoders:</b> the bins that get filled with noise are different everywhere, because the random numbers are. Some decoders also give another sound in special cases. This one
 * does what the specification says there:
 * <ul>
 *     <li>FFmpeg: the first block where only some of the channels have short blocks, SNR offsets that are 0 in only some of the channels, and blocks that reuse the delta bit allocation of the block before
 *     when that had none. In E-AC-3, version 9.0.2 has a wrong table for quantizer 4 of the {@link HybridTransform}: it always uses the vector behind the right one. It also ignores transients.</li>
 *     <li>Apple's decoder: it adds noise to coupled channels of E-AC-3 that isn't in the specification, and ignores the dynamic range control. Apart from a few very rare cases, everything else is
 *     the same.</li>
 * </ul>
 */
package de.keksuccino.persephone.media.video.ac3;
