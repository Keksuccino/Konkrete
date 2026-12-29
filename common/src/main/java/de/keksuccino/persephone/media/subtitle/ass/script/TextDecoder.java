package de.keksuccino.persephone.media.subtitle.ass.script;

import de.keksuccino.persephone.media.util.ByteAccess;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Finds out which encoding a text file has. Most files are UTF-8, but there are many old ones in the encodings of their language, and nothing in the file tells which one it is.
 */
public final class TextDecoder {

    static final byte[] BYTE_ORDER_MARK = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
    private static final long HIGH_BITS = 0x8080808080808080L;
    /** How much text gets looked at to find the encoding. Only lines with characters outside of ASCII count. */
    private static final int MAX_SAMPLE_SIZE = 1 << 15;
    /** How much of a file gets looked at to find out if it's UTF-16. */
    private static final int MAX_UTF16_SAMPLE_SIZE = 1 << 12;
    /** Files with this many times more right than wrong characters of UTF-8 are damaged, and not something else. In texts with another encoding, nearly all of them are wrong. */
    private static final int UTF8_FACTOR = 2;

    private TextDecoder() {
    }

    /**
     * Converts a text to UTF-8.
     *
     * @return The same array if it already is UTF-8, also with a byte order mark.
     */
    public static byte @NotNull [] toUtf8(byte @NotNull [] data) {
        Charset charset = detect(data);
        return charset.equals(StandardCharsets.UTF_8) ? data : new String(data, charset).getBytes(StandardCharsets.UTF_8);
    }

    /**
     * @param text UTF-8.
     * @return How many bytes the byte order mark at the start of the text has. 0 if there is none.
     */
    public static int getByteOrderMarkSize(byte @NotNull [] text) {
        return ScriptReader.startsWith(text, 0, text.length, BYTE_ORDER_MARK) ? BYTE_ORDER_MARK.length : 0;
    }

    /**
     * Finds the encoding of a text.
     */
    @NotNull
    static Charset detect(byte @NotNull [] data) {
        Charset unicode = detectUnicode(data);
        if (unicode != null) return unicode;
        if (isUtf8(data)) return hasJapaneseEscapes(data) ? getCharset("ISO-2022-JP", StandardCharsets.UTF_8) : StandardCharsets.UTF_8;
        return detectLanguage(data);
    }

    /**
     * Detects UTF-16 and UTF-32. Without a byte order mark, every second byte of most characters is 0.
     *
     * @return NULL if it's something else.
     */
    @Nullable
    private static Charset detectUnicode(byte[] data) {
        if (data.length < 4) return null;
        int start = ((data[0] & 0xFF) << 24) | ((data[1] & 0xFF) << 16) | ((data[2] & 0xFF) << 8) | (data[3] & 0xFF);
        if (start == 0xFFFE0000) return getCharset("UTF-32LE", StandardCharsets.UTF_16LE);
        if (start == 0x0000FEFF) return getCharset("UTF-32BE", StandardCharsets.UTF_16BE);
        if ((start >>> 16) == 0xFFFE) return StandardCharsets.UTF_16LE;
        if ((start >>> 16) == 0xFEFF) return StandardCharsets.UTF_16BE;
        int[] zeros = new int[2];
        int size = Math.min(data.length, MAX_UTF16_SAMPLE_SIZE);
        for (int i = 0; i < size; i++) {
            if (data[i] == 0) zeros[i & 1]++;
        }
        // Texts in Asian languages have at least line breaks and digits
        if (zeros[1] > ((size / 32) + (zeros[0] * 8))) return StandardCharsets.UTF_16LE;
        if (zeros[0] > ((size / 32) + (zeros[1] * 8))) return StandardCharsets.UTF_16BE;
        return null;
    }

    private static boolean isUtf8(byte[] data) {
        long right = 0L;
        long wrong = 0L;
        for (int i = 0; i < data.length; ) {
            if (data[i] >= 0) {
                // Most of the text is ASCII, so it's worth it to skip 8 bytes at once
                while ((i <= (data.length - Long.BYTES)) && (((long) ByteAccess.LONGS.get(data, i) & HIGH_BITS) == 0L)) i += Long.BYTES;
                while ((i < data.length) && (data[i] >= 0)) i++;
                continue;
            }
            int length = Integer.numberOfLeadingZeros(~(data[i] << 24));
            boolean valid = (length >= 2) && (length <= 4) && ((i + length) <= data.length);
            for (int j = 1; valid && (j < length); j++) valid = (data[i + j] & 0xC0) == 0x80;
            if (valid) {
                right++;
                i += length;
            } else {
                wrong++;
                i++;
            }
        }
        return right >= (wrong * UTF8_FACTOR);
    }

    /**
     * ISO-2022-JP only uses ASCII. It switches between its character sets with escape sequences.
     */
    private static boolean hasJapaneseEscapes(byte[] data) {
        for (int i = 0; i < (data.length - 2); i++) {
            if ((data[i] == 0x1B) && (data[i + 1] == '$') && ((data[i + 2] == 'B') || (data[i + 2] == '@'))) return true;
        }
        return false;
    }

    /**
     * Decodes a part of the text with every encoding, and takes the one that gives the most likely text in one of its languages.
     */
    private static Charset detectLanguage(byte[] data) {
        byte[] sample = getSample(data);
        Charset best = getCharset("windows-1252", StandardCharsets.ISO_8859_1);
        double bestCost = Double.MAX_VALUE;
        Map<String, String> texts = new HashMap<>();
        for (LanguageModel language : LanguageModel.values()) {
            for (String name : language.getCharsets()) {
                // Small versions of Java don't have the rare ones
                if (!Charset.isSupported(name)) continue;
                double cost = language.getCost(texts.computeIfAbsent(name, key -> new String(sample, Charset.forName(key))), bestCost);
                if (cost >= bestCost) continue;
                bestCost = cost;
                best = Charset.forName(name);
            }
        }
        return best;
    }

    private static Charset getCharset(String name, Charset fallback) {
        return Charset.isSupported(name) ? Charset.forName(name) : fallback;
    }

    /**
     * Collects lines that have something else than ASCII. In none of the encodings, a line break can be a part of another character.
     */
    private static byte[] getSample(byte[] data) {
        ByteArrayOutputStream sample = new ByteArrayOutputStream();
        int lineStart = 0;
        boolean ascii = true;
        for (int i = 0; (i <= data.length) && (sample.size() < MAX_SAMPLE_SIZE); i++) {
            if ((i < data.length) && (data[i] != '\n') && (data[i] != '\r')) {
                ascii &= data[i] >= 0;
                continue;
            }
            // A file without line breaks must not make the sample as large as the file
            if (!ascii) {
                int textStart = getTextStart(data, lineStart, i);
                sample.write(data, textStart, Math.min(i - textStart, MAX_SAMPLE_SIZE));
                sample.write('\n');
            }
            lineStart = i + 1;
            ascii = true;
        }
        return sample.toByteArray();
    }

    /**
     * The fields in front of the text of an event would make a text in any language look like a Western one.
     */
    private static int getTextStart(byte[] data, int start, int end) {
        if (!ScriptReader.startsWith(data, start, end, ScriptReader.DIALOGUE)) return start;
        int position = start;
        for (int i = 0; i < FormatLine.ASS_EVENTS.fields().size() - 1; i++) {
            while ((position < end) && (data[position] != ',')) position++;
            if (position == end) return start;
            position++;
        }
        return position;
    }

}
