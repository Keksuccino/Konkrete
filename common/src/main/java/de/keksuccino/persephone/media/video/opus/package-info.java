/**
 * The audio codec Opus: RFC 6716 with the corrections of RFC 8251, and the identification header of RFC 7845. {@link de.keksuccino.persephone.media.video.AudioDecoders} creates the decoder. All
 * section numbers belong to RFC 6716 if nothing else is written.<br><br>
 *
 * Opus consists of two codecs: SILK is made for speech and CELT for music. A packet has one or more frames with a length of 2.5 to 60 ms. A frame uses SILK, CELT, or both of them (hybrid), with SILK
 * for the frequencies up to 8 kHz and CELT for the ones above.<br><br>
 *
 * {@link de.keksuccino.persephone.media.video.opus.OpusDecoder} splits a packet into its frames. {@code FrameDecoder} decodes them one after another with both codecs, and puts the results together.
 * Both read the same frame with one {@link de.keksuccino.persephone.media.video.opus.RangeDecoder}: first SILK, then CELT. {@link de.keksuccino.persephone.media.video.opus.OpusPackets} has what
 * containers need to know about packets without decoding them.
 */
package de.keksuccino.persephone.media.video.opus;
