/**
 * Decodes videos in pure Java, without native libraries. Nothing in here needs the game, except for the player.
 * <ul>
 *     <li>{@link de.keksuccino.persephone.media.video.VideoReader} reads the information and the pictures of a file, for example for thumbnails.</li>
 *     <li>The {@code player} package plays videos with sound and subtitles.</li>
 *     <li>{@link de.keksuccino.persephone.media.video.Demuxers}, {@link de.keksuccino.persephone.media.video.VideoDecoders} and
 *     {@link de.keksuccino.persephone.media.video.AudioDecoders} are the single steps, for everything else.</li>
 * </ul>
 *
 * <table>
 *     <caption>Supported videos</caption>
 *     <tr><th></th><th>Supported</th><th>Not supported</th></tr>
 *     <tr><td>Container</td><td>MP4, also fragmented, WebM and MKV</td><td>Others, like AVI and OGV</td></tr>
 *     <tr><td>Video</td><td>AV1, VP9 and VP8 with 8-bit 4:2:0 colors, SDR</td><td>Other codecs like H.264 and H.265, 10-bit, 12-bit, 4:2:2, 4:4:4, HDR, transparency</td></tr>
 *     <tr><td>Audio</td><td>Opus and Vorbis, mono or stereo</td><td>Other codecs like AAC and MP3, surround sound</td></tr>
 *     <tr><td>Subtitles</td><td>ASS, SSA, SRT and PGS, as tracks in MKV files or in own files</td><td>Tracks in MP4 files, other formats like VobSub and WebVTT</td></tr>
 *     <tr><td>Size</td><td>Up to 8.9 million pixels, like 4096x2176</td><td>Larger videos, like 8K</td></tr>
 * </table>
 *
 * A {@link de.keksuccino.persephone.media.video.VideoFormatException} tells why a video isn't supported. If that's only the case for its audio, the video still works without sound.
 * Transparent videos get decoded without their transparency. Files can have several audio and subtitle tracks, but only one video track.<br><br>
 *
 * The CPU does all of the decoding, so 4K can be too much for slow computers. 1080p is the safest choice, 1440p is the highest recommended size. Lower frame rates and bitrates help
 * too.
 */
package de.keksuccino.persephone.media.video;
