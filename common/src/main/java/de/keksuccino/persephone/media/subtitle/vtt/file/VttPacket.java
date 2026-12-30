package de.keksuccino.persephone.media.subtitle.vtt.file;

import org.jetbrains.annotations.NotNull;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Makes the packets of WebVTT tracks. Every container stores cues in its own way, but {@link VttFile#addPacket} only knows one: a cue like in a file, always with a line for its ID, even if that's empty.
 */
public final class VttPacket {

    private VttPacket() {
    }

    /**
     * @param identifier The ID of the cue. Empty if it has none.
     * @param clock Which time in the text belongs to the start of the packet, in milliseconds. For texts whose timestamps count from the start of their packet, it's 0.
     * @param duration In milliseconds. 0 if it's unknown.
     * @param settings The settings of the cue, which stand behind the times in a file. Can be empty.
     * @param text Contains the text of the cue in UTF-8.
     */
    public static byte @NotNull [] create(@NotNull String identifier, long clock, long duration, @NotNull String settings, byte @NotNull [] text, int offset, int size) {
        long start = Math.max(0L, clock);
        byte[] head = (toLine(identifier) + "\n" + formatTime(start) + " --> " + formatTime(start + duration) + " " + toLine(settings) + "\n").getBytes(StandardCharsets.UTF_8);
        byte[] packet = new byte[head.length + size];
        System.arraycopy(head, 0, packet, 0, head.length);
        System.arraycopy(text, offset, packet, head.length, size);
        return packet;
    }

    /**
     * Only the text can have line breaks.
     */
    @NotNull
    private static String toLine(@NotNull String text) {
        return text.replace('\r', ' ').replace('\n', ' ');
    }

    @NotNull
    private static String formatTime(long millis) {
        return String.format(Locale.ROOT, "%02d:%02d:%02d.%03d", millis / 3_600_000L, (millis / 60_000L) % 60L, (millis / 1000L) % 60L, millis % 1000L);
    }

}
