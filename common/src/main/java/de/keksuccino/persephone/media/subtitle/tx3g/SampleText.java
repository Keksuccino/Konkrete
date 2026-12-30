package de.keksuccino.persephone.media.subtitle.tx3g;

import de.keksuccino.persephone.media.subtitle.font.MacRoman;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

/**
 * The text of a sample as code points, and how the numbers in the boxes behind it count them.<br><br>
 *
 * The specification says that styles, highlights and so on count characters. Programs don't agree on what that means for the characters above U+FFFF, which nearly always are emojis: some count one
 * character, and others two, like in UTF-16. {@link #chooseUnit(int[])} finds out what the numbers of a sample mean. Texts without such characters have no doubt.
 */
final class SampleText {

    private static final int UTF16_BIG_ENDIAN = 0xFEFF;
    private static final int UTF16_LITTLE_ENDIAN = 0xFFFE;

    private final int[] characters;
    /** For every character, how it gets counted at its start. One more for the end of the text. NULL if every character counts as one. */
    private int @Nullable [] positions;

    private SampleText(int[] characters, int @Nullable [] positions) {
        this.characters = characters;
        this.positions = positions;
    }

    /**
     * @param quickTime If it's a sample of QuickTime text. These can have an old encoding, and count bytes instead of characters.
     */
    @NotNull
    static SampleText decode(byte @NotNull [] data, int offset, int size, boolean quickTime) {
        int mark = (size >= 2) ? ByteBuffer.wrap(data).getShort(offset) & 0xFFFF : 0;
        if ((mark == UTF16_BIG_ENDIAN) || (mark == UTF16_LITTLE_ENDIAN)) {
            Charset charset = (mark == UTF16_BIG_ENDIAN) ? StandardCharsets.UTF_16BE : StandardCharsets.UTF_16LE;
            return new SampleText(new String(data, offset + 2, size - 2, charset).codePoints().toArray(), null);
        }
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(data, offset, size)).toString();
        } catch (CharacterCodingException ex) {
            if (quickTime) return new SampleText(MacRoman.decode(data, offset, size).chars().toArray(), null);
            text = new String(data, offset, size, StandardCharsets.UTF_8);
        }
        int[] characters = text.codePoints().toArray();
        return new SampleText(characters, quickTime ? count(characters, true) : null);
    }

    /**
     * @param bytes If the characters get counted by their bytes in UTF-8, and not by their units in UTF-16.
     */
    private static int[] count(int[] characters, boolean bytes) {
        int[] positions = new int[characters.length + 1];
        for (int i = 0; i < characters.length; i++) {
            int character = characters[i];
            int size = !bytes ? Character.charCount(character) : (character < 0x80) ? 1 : (character < 0x800) ? 2 : (character < 0x10000) ? 3 : 4;
            positions[i + 1] = positions[i] + size;
        }
        return positions;
    }

    /**
     * Decides if characters above U+FFFF count as one or as two. Nobody gives a style to a part of a word, at least not often, so the way that cuts fewer words is the right one.
     *
     * @param edges All starts and ends in the boxes of the sample.
     */
    void chooseUnit(int @NotNull [] edges) {
        if (this.positions != null) return;
        boolean simple = true;
        for (int character : this.characters) simple &= Character.isBmpCodePoint(character);
        if (simple) return;
        int cuts = this.countCuts(edges);
        this.positions = count(this.characters, false);
        if (this.countCuts(edges) >= cuts) this.positions = null;
    }

    private int countCuts(int[] edges) {
        int cuts = 0;
        for (int edge : edges) {
            int index = this.toIndex(edge);
            if ((index > 0) && (index < this.characters.length) && Character.isLetterOrDigit(this.characters[index - 1]) && Character.isLetterOrDigit(this.characters[index])) cuts++;
        }
        return cuts;
    }

    /**
     * Turns a number from one of the boxes into an index in {@link #getCharacters()}. Numbers behind the end of the text give the end.
     */
    int toIndex(int number) {
        if (this.positions == null) return Math.max(0, Math.min(number, this.characters.length));
        int low = 0;
        int high = this.characters.length;
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (this.positions[middle] < number) {
                low = middle + 1;
            } else {
                high = middle;
            }
        }
        return low;
    }

    /**
     * Nobody is allowed to change the array.
     */
    int @NotNull [] getCharacters() {
        return this.characters;
    }

}
