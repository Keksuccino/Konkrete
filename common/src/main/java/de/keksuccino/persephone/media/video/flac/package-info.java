/**
 * The audio codec FLAC. All section numbers in here belong to RFC 9639. {@link de.keksuccino.persephone.media.video.AudioDecoders} creates the decoder, and {@link FlacPackets} has what containers
 * need to know about packets without decoding them.<br><br>
 *
 * FLAC makes sound smaller without changing it, so every sample is exactly the original one after decoding. It uses that sound goes on nearly like it did before: a simple formula guesses every sample
 * from the ones before it, and only the difference to the real sample gets stored. All classes use these words:
 * <ul>
 *     <li><b>Frame:</b> a packet, the samples of all channels for a short time. A frame can be decoded without the ones before it.</li>
 *     <li><b>Block:</b> the samples of a frame, up to 65535 per channel, normally 4096. That number is the block size.</li>
 *     <li><b>Subframe:</b> the samples of one channel in a frame.</li>
 *     <li><b>Predictor:</b> the formula that guesses the samples. Its order is the number of samples before the current one that it needs. There are some fixed ones ({@link FixedPredictor}), and ones
 *     that the encoder makes to fit to the sound ({@link LinearPredictor}).</li>
 *     <li><b>Residual:</b> the differences between the guesses and the real samples, see {@link ResidualReader}.</li>
 *     <li><b>Side channel:</b> the difference between left and right, which can be stored instead of one of them, see {@link StereoRestorer}.</li>
 * </ul>
 *
 * {@link FlacDecoder} does this with every packet:
 * <ol>
 *     <li>The {@link FrameHeader} tells the format of the frame. A few things can be missing in there, those are in the {@link FlacHeaders} of the track.</li>
 *     <li>The {@link SubframeDecoder} decodes the samples of every channel: it reads the residual and adds the guesses of the predictor to it.</li>
 *     <li>The {@link StereoRestorer} turns a side channel into the left or the right one.</li>
 *     <li>A checksum at the end of the frame tells if everything was intact. Without that, broken data would be loud noise. {@link FrameDecoder} does all of the steps up to here.</li>
 *     <li>The {@link de.keksuccino.persephone.media.video.audio.ChannelMixer} turns the samples into the 16-bit mono or stereo sound that gets played.</li>
 * </ol>
 */
package de.keksuccino.persephone.media.video.flac;
