/**
 * What all containers have in common. A container is the format of a video file, like MP4 or MKV. It stores the pictures, the sound and the subtitles together in one file.<br>
 * This package is only for code that needs the still encoded data of a video. {@link de.keksuccino.persephone.media.video.VideoReader} already gives finished pictures, and
 * {@link de.keksuccino.persephone.media.video.player.VideoPlayer} plays videos with sound.<br><br>
 *
 * This is the way from a file to its data:
 * <ul>
 *     <li>A {@link ByteSource} is where the bytes come from, for example a {@link FileByteSource}.</li>
 *     <li>{@link de.keksuccino.persephone.media.video.Demuxers#open(ByteSource)} finds out which container it is, and opens the {@link Demuxer} for it.</li>
 *     <li>The demuxer tells which tracks the file has. Every one has a {@link TrackInfo}, and the ones that can get played also have a {@link VideoTrackInfo}, {@link AudioTrackInfo} or
 *     {@link SubtitleTrackInfo}, which their decoder needs.</li>
 *     <li>Then it gives one {@link Packet} after the other. The decoders turn them into pictures and sound.</li>
 * </ul>
 * {@link Demuxer#getChapters()} lists every {@link Chapter} of the video, with its times and its name in all languages that the file has.<br><br>
 *
 * The containers themselves are in packages of their own: {@code mp4}, and {@code matroska} for MKV and WebM. {@link SourceReader}, {@link TrackList}, {@link ChapterList},
 * {@link AudioPacketLengths}, {@link AudioFormat} and {@link LanguageTags} are internal helpers for these two.
 */
package de.keksuccino.persephone.media.video.container;
