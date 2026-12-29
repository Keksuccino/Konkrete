package de.keksuccino.persephone.file.brotli;

import org.jetbrains.annotations.NotNull;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * The words that every Brotli decoder knows. Streams can use them like text that already came before, and most of the time with small changes, like a space at the end.
 */
final class BrotliDictionary {

    static final int MIN_LENGTH = 4;
    static final int MAX_LENGTH = 24;

    /** The dictionary of the format from Google, see the credits. */
    private static final String FILE = "/assets/persephone/brotli/dictionary.bin";
    /** For every length, how many bits the number of a word has. The words are sorted by their length. */
    private static final byte[] INDEX_BITS = {0, 0, 0, 0, 10, 10, 11, 11, 10, 10, 10, 10, 10, 9, 9, 8, 7, 7, 8, 7, 7, 6, 6, 5, 5};
    /**
     * All ways to change a word, separated by {@code |}. First comes the kind of the change: {@code 0} for nothing, {@code 1} for an upper case letter at the start, {@code 2} for only upper case letters, {@code A} to {@code I} for
     * leaving out the first 1 to 9 letters, {@code a} to {@code i} for leaving out the last ones. After that come the text in front of the word, a {@code #}, and the text behind it.
     */
    private static final String CHANGES = "0#|0# |0 # |A#|1# |0# the |0 #|0s # |0# of |1#|0# and |B#|a#|0, # |0#, |1 # |0# in |0# to |0e # |0#\"|0#.|0#\">|0#\n|c#|0#]|0# for |C#|b#|0# a |0# that |1 #|0#. |0.#|0 #, |D#|0# with |0#'|"
            + "0# from |0# by |E#|F#|0 the #|d#|0#. The |2#|0# on |0# as |0# is |g#|a#ing |0#\n\t|0#:|0 #. |0#ed |I#|G#|f#|0#(|1#, |h#|0# at |0#ly |0 the # of |e#|i#|1 #, |1#\"|0.#(|2# |1#\">|0#=\"|0 #.|"
            + "0.com/#|0 the # of the |1#'|0#. This |0#,|0.# |1#(|1#.|0# not |0 #=\"|0#er |2 # |0#al |2 #|0#='|2#\"|1#. |0 #(|0#ful |1 #. |0#ive |0#less |2#'|0#est |1 #.|2#\">|0 #='|1#,|0#ize |2#.|"
            + "0\u00A0#|0 #,|1#=\"|2#=\"|0#ous |2#, |1#='|1 #,|2 #=\"|2 #, |2#,|2#(|2#. |2 #.|2#='|2 #. |1 #=\"|2 #='|1 #='";

    private final byte[] words;
    private final int[] offsets = new int[MAX_LENGTH + 1];
    private final String[] changes = CHANGES.split("\\|");

    private BrotliDictionary(byte @NotNull [] words) {
        this.words = words;
        for (int length = MIN_LENGTH; length < MAX_LENGTH; length++) {
            this.offsets[length + 1] = this.offsets[length] + (length << INDEX_BITS[length]);
        }
    }

    @NotNull
    static BrotliDictionary load() throws IOException {
        try (InputStream in = BrotliDictionary.class.getResourceAsStream(FILE)) {
            if (in == null) throw new FileNotFoundException("The Brotli dictionary is missing: " + FILE);
            return new BrotliDictionary(in.readAllBytes());
        }
    }

    /**
     * Writes a word with its changes.
     *
     * @param length the length without the changes, from {@link #MIN_LENGTH} to {@link #MAX_LENGTH}
     * @param id contains the number of the word and the number of the change
     * @return how many bytes got written
     */
    int write(int length, int id, byte @NotNull [] target, int position, int end) throws IOException {
        int change = id >>> INDEX_BITS[length];
        if (change >= this.changes.length) throw new IOException("The Brotli stream uses a word that doesn't exist");
        int word = this.offsets[length] + ((id & ((1 << INDEX_BITS[length]) - 1)) * length);
        String description = this.changes[change];
        char kind = description.charAt(0);
        int separator = description.indexOf('#');
        byte[] before = description.substring(1, separator).getBytes(StandardCharsets.UTF_8);
        byte[] after = description.substring(separator + 1).getBytes(StandardCharsets.UTF_8);
        int omittedStart = ((kind >= 'A') && (kind <= 'I')) ? Math.min(length, (kind - 'A') + 1) : 0;
        int omittedEnd = (kind >= 'a') ? Math.min(length, (kind - 'a') + 1) : 0;
        int kept = length - omittedStart - omittedEnd;
        int written = before.length + kept + after.length;
        if (written > (end - position)) throw new IOException("The Brotli stream has more data than it should");
        int start = position + before.length;
        System.arraycopy(before, 0, target, position, before.length);
        System.arraycopy(this.words, word + omittedStart, target, start, kept);
        System.arraycopy(after, 0, target, start + kept, after.length);
        if (kind == '1') toUpperCase(target, start, start + kept);
        for (int i = start; (kind == '2') && (i < (start + kept));) {
            i += toUpperCase(target, i, start + kept);
        }
        return written;
    }

    /**
     * Changes a single letter. Outside of ASCII, that's only right for some alphabets, but the format wants it exactly like this.
     *
     * @return how many bytes the letter has in UTF-8
     */
    private static int toUpperCase(byte[] text, int position, int end) {
        int first = text[position] & 0xFF;
        if (first < 0xC0) {
            if ((first >= 'a') && (first <= 'z')) text[position] ^= 32;
            return 1;
        }
        if (first < 0xE0) {
            if ((position + 1) < end) text[position + 1] ^= 32;
            return 2;
        }
        if ((position + 2) < end) text[position + 2] ^= 5;
        return 3;
    }

}
