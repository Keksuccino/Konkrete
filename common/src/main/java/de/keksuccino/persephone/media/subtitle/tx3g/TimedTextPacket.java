package de.keksuccino.persephone.media.subtitle.tx3g;

import de.keksuccino.persephone.media.util.ByteAccess;
import org.jetbrains.annotations.NotNull;

/**
 * The packets of a Timed Text track: the sample of the video file, with two numbers in front of it that the file has somewhere else. The demuxer makes them, and only the renderer in this package
 * reads them.
 */
public final class TimedTextPacket {

    /** Where the sample starts. */
    static final int HEADER_SIZE = 8;

    private TimedTextPacket() {
    }

    /**
     * @param entry Index in {@link TimedTextSetup#entries()}.
     * @param skippedMillis How much of the sample is over when the packet starts, in milliseconds. Only greater than 0 if an edit list of the file cuts off the start of the sample. Everything that
     * moves or changes its color still has to happen at the right time then.
     */
    public static byte @NotNull [] create(int entry, int skippedMillis, byte @NotNull [] sample) {
        byte[] packet = new byte[HEADER_SIZE + sample.length];
        ByteAccess.BIG_ENDIAN_INTS.set(packet, 0, entry);
        ByteAccess.BIG_ENDIAN_INTS.set(packet, Integer.BYTES, skippedMillis);
        System.arraycopy(sample, 0, packet, HEADER_SIZE, sample.length);
        return packet;
    }

    /**
     * Returns only the text of a sample, without everything that decides how it looks. Chapters use the same samples as subtitles.
     *
     * @param sample The sample as it is in the file.
     * @param quickTime See {@link TimedTextSetup.Entry}.
     * @return Empty if there is no text.
     */
    @NotNull
    public static String readText(byte @NotNull [] sample, boolean quickTime) {
        TextSample text = TextSample.read(sample, 0, sample.length, quickTime);
        if (text == null) return "";
        int[] characters = text.getCharacters();
        return new String(characters, 0, characters.length);
    }

    static int getEntry(byte @NotNull [] data, int offset) {
        return (int) ByteAccess.BIG_ENDIAN_INTS.get(data, offset);
    }

    static int getSkippedMillis(byte @NotNull [] data, int offset) {
        return (int) ByteAccess.BIG_ENDIAN_INTS.get(data, offset + Integer.BYTES);
    }

}
