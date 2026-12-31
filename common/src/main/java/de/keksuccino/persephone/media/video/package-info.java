/**
 * Decodes videos in pure Java, without native libraries. Nothing in here needs the game, except for the player.
 * <ul>
 *     <li>{@link de.keksuccino.persephone.media.video.player.VideoPlayer} plays videos with sound and subtitles, and can jump to their chapters.</li>
 *     <li>{@link de.keksuccino.persephone.media.video.VideoReader} reads single pictures, for example for thumbnails, and tells the size, the duration, the frame rate and the chapters of a video.</li>
 * </ul>
 * Everything else needs the single steps, for example to list all tracks of a file, or to get the samples of its sound:
 * <ul>
 *     <li>{@link de.keksuccino.persephone.media.video.Demuxers} opens a file and gives its tracks and their packets. A packet is a small piece of a track that is still encoded.</li>
 *     <li>{@link de.keksuccino.persephone.media.video.VideoDecoders} creates the decoder that turns the packets of the video into pictures.</li>
 *     <li>{@link de.keksuccino.persephone.media.video.AudioDecoders} creates the decoder that turns the packets of an audio track into 16-bit samples.</li>
 * </ul>
 *
 * <table>
 *     <caption>Supported videos</caption>
 *     <tr><th></th><th>Supported</th><th>Not supported</th></tr>
 *     <tr><td>Container</td><td>MP4, also fragmented, WebM and MKV</td><td>Others, like AVI and OGV</td></tr>
 *     <tr><td>Video</td><td>AV1, VP9 and VP8</td><td>Other codecs like H.264 and H.265, transparency</td></tr>
 *     <tr><td>Colors</td><td>8, 10 and 12 bits, 4:2:0, 4:2:2, 4:4:0, 4:4:4, RGB and black and white. HDR (PQ, HLG) gets converted to the colors of a normal screen</td><td>Showing HDR as HDR, because the game
 *     only draws normal colors</td></tr>
 *     <tr><td>Audio</td><td>Opus, Vorbis, MP3, FLAC, AC-3, E-AC-3 and PCM. Surround sound gets mixed to stereo</td><td>Other codecs like AAC and DTS, and additional 3D sound in E-AC-3, which plays
 *     as normal surround sound</td></tr>
 *     <tr><td>Subtitles</td><td>ASS, SSA, SRT, WebVTT and PGS, as tracks in MKV files or in separate files. In MP4 files, WebVTT and Timed Text</td><td>Other formats like VobSub, closed captions and TTML</td></tr>
 *     <tr><td>Chapters</td><td>In all containers, also in several languages and inside of each other</td><td>Playing the chapters of MKV files in another order or from other files. The video always plays from
 *     its start to its end</td></tr>
 *     <tr><td>Picture size</td><td>Up to 8.9 million pixels, like 4096x2176, and up to 8192 pixels per side</td><td>Larger videos, like 8K</td></tr>
 * </table>
 *
 * A {@link de.keksuccino.persephone.media.video.VideoFormatException} tells why a video isn't supported. If that's only the case for its audio, the video still works without sound.
 * Transparent videos get decoded without their transparency. Files can have several audio and subtitle tracks to choose from, but only one of their video tracks can get played.<br><br>
 *
 * The CPU does all of the decoding, so 4K can be too much for slow computers. 1080p is the safest choice, 1440p is the highest recommended size. Lower frame rates and bitrates help
 * too. Videos with 10 bits need a bit more time per picture, and twice the memory.<br><br>
 *
 * Web videos start to play while the rest of them still gets downloaded. <b>Many MP4 files can't do that:</b> they have their index (the moov box) at the end, so they only start when everything
 * is downloaded. People who make videos for the web should know about this, because it looks like a very slow start to them. The index has to be at the start of the file, which is an option called
 * "fast start" or "web optimized" in many programs. FFmpeg can also fix finished videos, without changing their quality:
 * <pre>{@code ffmpeg -i input.mp4 -map 0 -c copy -movflags +faststart output.mp4}</pre>
 * WebM and MKV files normally start right away, and it doesn't matter for files on the drive.<br><br>
 *
 * Web videos can have any size, and the download can take as long as it needs. It only gets cancelled if the server doesn't send anything for 30 seconds. The video is on the drive while it's open,
 * so it also stops loading when less than 2 GB are free there. Mods can set stricter limits.
 */
package de.keksuccino.persephone.media.video;
