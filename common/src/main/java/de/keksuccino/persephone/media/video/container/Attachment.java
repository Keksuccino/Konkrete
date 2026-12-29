package de.keksuccino.persephone.media.video.container;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/**
 * A file inside of a video file, like a font for its subtitles or a cover image. {@link Demuxer#readAttachment(Attachment)} reads its content.
 *
 * @param name The file name, can be empty.
 * @param mimeType What kind of file it is, like "font/ttf". Can be empty and is often wrong.
 * @param size Size in bytes.
 * @param position Where the content is in the video file. Only the demuxer needs it.
 */
public record Attachment(@NotNull String name, @NotNull String mimeType, long size, @ApiStatus.Internal long position) {
}
