/**
 * The audio codec MP3, which is short for MPEG-1 Audio Layer III. The versions MPEG-2 and MPEG-2.5 are the same for lower sample rates. All section and table numbers in here belong to the document
 * "MPEG-Layer3 Bitstream Syntax and Decoding" (Fraunhofer IIS, 1997), which describes everything of ISO/IEC 11172-3, ISO/IEC 13818-3 and MPEG-2.5 that belongs to this codec.
 * {@link de.keksuccino.persephone.media.video.AudioDecoders} creates the decoder, and {@link Mp3Packets} has what containers need to know about packets without decoding them.<br><br>
 *
 * A frame doesn't have samples, but their spectrum: how strong every frequency is. All classes use these words:
 * <ul>
 *     <li><b>Frame:</b> a small header and the data for 1152 samples per channel (MPEG-1) or 576 (the others). A packet normally has one frame.</li>
 *     <li><b>Granule:</b> 576 samples per channel. Frames of MPEG-1 have two of them.</li>
 *     <li><b>Line:</b> one of the 576 frequencies of a granule.</li>
 *     <li><b>Subband:</b> 18 neighboring lines. There are 32.</li>
 *     <li><b>Band:</b> a group of neighboring lines that share a scale factor, see {@link ScaleFactorBands}. Higher bands have more lines.</li>
 *     <li><b>Short blocks:</b> a granule can have three short spectrums with 192 lines behind each other in time, instead of a single long one. That's better for sudden sounds.</li>
 *     <li><b>Side info:</b> the settings of a frame, right behind its header, see {@link SideInfo}.</li>
 *     <li><b>Main data:</b> everything else of a frame. It normally starts in the frames before, see {@link BitReservoir}.</li>
 *     <li><b>Joint stereo:</b> two ways to store both channels together, see {@link JointStereo}.</li>
 * </ul>
 *
 * {@link FrameDecoder} does this with every frame:
 * <ol>
 *     <li>It reads the side info and collects the main data.</li>
 *     <li>For every channel, it reads the {@link ScaleFactors} and the quantized values of the lines, which are stored with Huffman codes, see {@link QuantizedLines}.</li>
 *     <li>The {@link Requantizer} turns them into the real values of the lines.</li>
 *     <li>{@link JointStereo} calculates the left and the right channel out of what is stored.</li>
 *     <li>The {@link HybridFilterbank} turns the 18 lines of every subband into 18 samples of that subband.</li>
 *     <li>The {@link PolyphaseFilterbank} mixes one sample of all 32 subbands at a time into 32 samples of the sound.</li>
 * </ol>
 */
package de.keksuccino.persephone.media.video.mp3;
