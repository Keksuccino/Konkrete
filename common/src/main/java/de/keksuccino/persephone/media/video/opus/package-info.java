/**
 * The audio codec Opus: RFC 6716 with the corrections of RFC 8251, and the identification header of RFC 7845.<br><br>
 *
 * {@link de.keksuccino.persephone.media.video.opus.OpusDecoder} splits a packet into its frames. {@code FrameDecoder} decodes them one after another with the two codecs that Opus consists of, SILK for
 * speech and CELT for music, and puts the results together. Both read the same frame with one {@link de.keksuccino.persephone.media.video.opus.RangeDecoder}: first SILK, then CELT.
 * {@link de.keksuccino.persephone.media.video.opus.OpusPackets} has what containers need to know about packets without decoding them.
 */
package de.keksuccino.persephone.media.video.opus;
