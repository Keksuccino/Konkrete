/**
 * The audio codec AC-3. All section and table numbers in here belong to the specification ETSI TS 102 366 (V1.4.1), which is the same standard as ATSC A/52. Its annex E describes E-AC-3, which is a
 * different format and not supported. {@link de.keksuccino.persephone.media.video.AudioDecoders} creates the decoder, and {@link Ac3Packets} has what containers need to know about packets without
 * decoding them.<br><br>
 *
 * A packet is a frame with 1536 samples per channel, and can be decoded without the ones before it. It doesn't have samples, but their spectrum: how strong every frequency is. All classes use these
 * words:
 * <ul>
 *     <li><b>Block:</b> 256 new samples. Every frame has 6 of them. They only have what is different from the block before.</li>
 *     <li><b>Bin:</b> one of the 256 values of a spectrum. It consists of an <b>exponent</b>, which tells roughly how loud it is, and a <b>mantissa</b> with the exact value. It's the mantissa divided
 *     by 2 to the power of the exponent.</li>
 *     <li><b>Quantizer:</b> how precise a mantissa is, and so how many bits it has. The ear hears some bins better than others, and {@link BitAllocation} calculates that from the exponents.</li>
 *     <li><b>Coupling:</b> several channels can share one spectrum for their high frequencies, see {@link Coupling}.</li>
 *     <li><b>Rematrixing:</b> stereo sound can be stored as the sum and the difference of both channels. That needs fewer bits if they are similar.</li>
 *     <li><b>Low frequency channel (LFE):</b> the ".1" of 5.1 sound. It only has 7 bins.</li>
 * </ul>
 *
 * {@link Ac3Decoder} does this with every frame:
 * <ol>
 *     <li>It checks the checksum and reads the {@link FrameHeader}, which tells the channels.</li>
 *     <li>{@link BlockDecoder} reads a block: first the settings and exponents of all channels, then their mantissas with {@link MantissaReader}. After undoing the coupling and the rematrixing, it
 *     has the finished spectrum of every channel.</li>
 *     <li>{@link BlockSynthesis} turns the spectrums into samples, and overlaps them with the ones of the block before.</li>
 *     <li>When all 6 blocks are finished, the {@link de.keksuccino.persephone.media.video.audio.ChannelMixer} mixes the channels to stereo.</li>
 * </ol>
 *
 * Frames also tell how loud speech is on average ("dialnorm"), so that players can play everything with the same volume. This decoder ignores it: all videos sound as loud as they are in the file, no
 * matter which codec they use.<br><br>
 *
 * <b>Comparing with other decoders:</b> the bins that get filled with noise are different everywhere, because the random numbers are. FFmpeg also gives another sound in some special cases: the first
 * block where only some of the channels have short blocks, SNR offsets that are 0 in only some of the channels, and blocks that reuse the delta bit allocation of the block before when that had none.
 * This decoder does what the specification says there, and Apple's decoder gives the same sound.
 */
package de.keksuccino.persephone.media.video.ac3;
