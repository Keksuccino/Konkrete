/**
 * The audio codec Vorbis. All section numbers in here belong to the "Vorbis I specification" of Xiph.Org. {@link de.keksuccino.persephone.media.video.AudioDecoders} creates the decoder, and
 * {@link VorbisPackets} has what containers need to know about packets without decoding them.<br><br>
 *
 * A packet doesn't have samples, but their spectrum: how strong every frequency is. It's stored as a rough curve and the fine details, which get multiplied. How exactly that works is
 * different in every file. The headers at the start of a track have all of these tables and settings, and the packets only refer to them by number. All classes use these words:
 * <ul>
 *     <li><b>Block:</b> the samples of one packet, 64 to 8192. Every block overlaps with the ones before and after it. A track can switch between two block sizes.</li>
 *     <li><b>Mode:</b> what a packet chooses with its first bits: a block size and a mapping, see {@link VorbisHeaders}.</li>
 *     <li><b>Mapping:</b> how the channels are stored, see {@link Mapping}. It splits them into groups that use the same floor and residue. Such a group is called <b>submap</b>.</li>
 *     <li><b>Codebook:</b> a table that turns bits into numbers or into several values at once, see {@link Codebook}. Values that come often need fewer bits.</li>
 *     <li><b>Floor:</b> the rough curve of the spectrum, see {@link Floor}.</li>
 *     <li><b>Residue:</b> the fine details of the spectrum, see {@link Residue}.</li>
 *     <li><b>Coupling:</b> two channels can be stored as magnitude and angle instead of left and right. That needs fewer bits if they are similar.</li>
 * </ul>
 *
 * {@link VorbisDecoder} does this with every packet:
 * <ol>
 *     <li>It reads the mode.</li>
 *     <li>It reads the floors of all channels, and then their residues.</li>
 *     <li>It undoes the coupling, and multiplies the residue of every channel with its floor. That's the finished spectrum.</li>
 *     <li>The {@link de.keksuccino.persephone.media.video.audio.InverseMdct} turns the spectrum into a block of samples.</li>
 *     <li>{@link OverlapAdd} mixes the block with the one before.</li>
 *     <li>The {@link de.keksuccino.persephone.media.video.audio.ChannelMixer} rounds the samples to 16 bits. Surround sound gets mixed to stereo before that.</li>
 * </ol>
 */
package de.keksuccino.persephone.media.video.vorbis;
