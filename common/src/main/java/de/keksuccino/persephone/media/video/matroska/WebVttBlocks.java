package de.keksuccino.persephone.media.video.matroska;

import de.keksuccino.persephone.media.subtitle.vtt.file.VttPacket;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.charset.StandardCharsets;

/**
 * Turns blocks with WebVTT cues into packets. There are two ways to store them:
 * <ul>
 *     <li><code>S_TEXT/WEBVTT</code>, the official one of Matroska: the block only has the text, and all timestamps in it count from the start of the block. The first line of the additional data of the
 *     block has the settings, the second one the ID, and everything behind them are comments.</li>
 *     <li><code>D_WEBVTT</code>, the one of WebM: the block has the ID, the settings and the text, each starting on a new line. The timestamps in the text are times of the complete video.</li>
 * </ul>
 */
final class WebVttBlocks {

    private static final byte[] EMPTY = new byte[0];

    private WebVttBlocks() {
    }

    /**
     * @param official If the track uses the way of Matroska.
     * @param addition The additional data of the block, NULL if there is none. The way of WebM never has any.
     * @param time When the block starts in the file, in milliseconds.
     * @param duration In milliseconds.
     */
    static byte @NotNull [] createPacket(boolean official, byte @NotNull [] frame, byte @Nullable [] addition, long time, long duration) {
        byte[] lines = official ? ((addition != null) ? addition : EMPTY) : frame;
        int firstEnd = findLineEnd(lines, 0);
        int secondStart = Math.min(firstEnd + 1, lines.length);
        int secondEnd = findLineEnd(lines, secondStart);
        String first = new String(lines, 0, firstEnd, StandardCharsets.UTF_8);
        String second = new String(lines, secondStart, secondEnd - secondStart, StandardCharsets.UTF_8);
        if (official) return VttPacket.create(second, 0, duration, first, frame, 0, frame.length);
        int text = Math.min(secondEnd + 1, frame.length);
        return VttPacket.create(first, time, duration, second, frame, text, frame.length - text);
    }

    private static int findLineEnd(byte[] text, int position) {
        while (position < text.length && text[position] != '\n') position++;
        return position;
    }

}
