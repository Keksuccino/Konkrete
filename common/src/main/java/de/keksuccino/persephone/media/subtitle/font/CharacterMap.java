package de.keksuccino.persephone.media.subtitle.font;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/**
 * Finds the glyphs of characters with the <code>cmap</code> table. Fonts can have several encodings there. Which one counts is the same decision in all renderers of ASS: Unicode for Windows, then any other one for
 * Windows, then Unicode for other systems, then whatever comes first.
 */
final class CharacterMap {

    /** Has no characters. */
    static final CharacterMap EMPTY = new CharacterMap(FontTable.EMPTY, 0, 0);

    private static final int PLATFORM_UNICODE = 0;
    private static final int PLATFORM_MACINTOSH = 1;
    private static final int PLATFORM_ISO = 2;
    private static final int PLATFORM_WINDOWS = 3;
    private static final int UNICODE_VARIATIONS = 5;
    private static final int WINDOWS_SYMBOL = 0;
    private static final int WINDOWS_UNICODE_BMP = 1;
    private static final int WINDOWS_UNICODE_FULL = 10;
    /** The encodings 2 to 6 of the Windows platform: Japanese, simplified Chinese, traditional Chinese, and two Korean ones. */
    private static final String[] WINDOWS_CHARSETS = {"windows-31j", "GBK", "x-windows-950", "x-windows-949", "x-Johab"};
    /** Real fonts have up to about 10. */
    private static final int MAX_ENCODINGS = 64;
    /** Symbol fonts have their characters in a private area of Unicode, at this position plus the usual code. */
    private static final int SYMBOL_AREA = 0xF000;

    private final List<Encoding> encodings;
    @Nullable
    private final Encoding main;
    @Nullable
    private final VariationTable variations;
    private final int glyphCount;

    /**
     * @param windowsCharset The high byte of <code>fsSelection</code>. Old symbol fonts store the character set of Windows there.
     */
    CharacterMap(@NotNull FontTable table, int windowsCharset, int glyphCount) {
        this.glyphCount = glyphCount;
        this.encodings = new ArrayList<>();
        VariationTable variations = null;
        int count = Math.min(table.u16(2), MAX_ENCODINGS);
        for (int i = 0; i < count; i++) {
            int platform = table.u16(4 + i * 8);
            int encoding = table.u16(6 + i * 8);
            int start = table.i32(8 + i * 8);
            if (platform == PLATFORM_UNICODE && encoding == UNICODE_VARIATIONS) {
                if (start > 0 && table.u16(start) == 14) variations = new VariationTable(table, start);
                continue;
            }
            CharacterTable characters = CharacterTable.open(table, start);
            if (characters != null) this.encodings.add(new Encoding(characters, platform, encoding, windowsCharset));
        }
        this.variations = variations;
        this.main = this.chooseMain();
    }

    @Nullable
    private Encoding chooseMain() {
        Encoding best = null;
        int bestRank = 0;
        for (Encoding encoding : this.encodings) {
            // The first one counts, apart from Unicode for other systems, where the last one does
            int rank = encoding.getRank();
            if (rank > bestRank || rank == bestRank && encoding.isOtherUnicode()) {
                best = encoding;
                bestRank = rank;
            }
        }
        return best;
    }

    int find(int codepoint) {
        if (this.main == null) return 0;
        int glyph = this.main.find(codepoint);
        // Fonts can claim to be symbol fonts without having their characters where they belong. Then another encoding knows them, or they stand there with their normal codes
        if (glyph == 0 && this.main.isSymbol() && this.main.characters.find(codepoint) != 0) {
            for (int i = 0; i < this.encodings.size() && glyph == 0; i++) glyph = this.encodings.get(i).find(codepoint);
            if (glyph == 0) glyph = this.main.characters.find(codepoint);
        }
        return (glyph > 0 && glyph < this.glyphCount) ? glyph : 0;
    }

    int find(int codepoint, int variationSelector) {
        if (this.variations == null) return 0;
        int glyph = this.variations.find(codepoint, variationSelector, this.find(codepoint));
        return (glyph < this.glyphCount) ? glyph : 0;
    }

    /**
     * The areas with 256 characters each that the font can have characters in. There can still be gaps in them. Empty for symbol fonts and fonts with old encodings.
     */
    @NotNull
    BitSet getPages() {
        BitSet pages = new BitSet();
        if (this.main != null && this.main.isUnicode()) this.main.characters.addPages(pages);
        return pages;
    }

    /**
     * A table together with the meaning of its codes.
     */
    private static final class Encoding {

        private final CharacterTable characters;
        private final int platform;
        private final int encoding;
        private final int windowsCharset;
        /** For the encodings from before Unicode. NULL if there is none, or if this Java installation doesn't know it. */
        @Nullable
        private final Charset charset;

        private Encoding(@NotNull CharacterTable characters, int platform, int encoding, int windowsCharset) {
            this.characters = characters;
            this.platform = platform;
            this.encoding = encoding;
            this.windowsCharset = windowsCharset;
            String name = (platform == PLATFORM_WINDOWS && encoding >= 2 && encoding < 2 + WINDOWS_CHARSETS.length) ? WINDOWS_CHARSETS[encoding - 2] : null;
            this.charset = (name != null && Charset.isSupported(name)) ? Charset.forName(name) : null;
        }

        private boolean isUnicode() {
            return this.platform == PLATFORM_WINDOWS ? this.encoding == WINDOWS_UNICODE_BMP || this.encoding == WINDOWS_UNICODE_FULL : this.isOtherUnicode();
        }

        private boolean isOtherUnicode() {
            return this.platform == PLATFORM_UNICODE || this.platform == PLATFORM_ISO;
        }

        private boolean isSymbol() {
            return this.platform == PLATFORM_WINDOWS && this.encoding == WINDOWS_SYMBOL;
        }

        private boolean isOldArabic() {
            return this.windowsCharset == OldArabicEncoding.SIMPLIFIED || this.windowsCharset == OldArabicEncoding.TRADITIONAL;
        }

        private int getRank() {
            if (this.platform != PLATFORM_WINDOWS) return !this.isOtherUnicode() ? 1 : (this.encoding == 4) ? 3 : 2;
            return (this.encoding == WINDOWS_UNICODE_FULL) ? 6 : (this.encoding == WINDOWS_UNICODE_BMP) ? 5 : 4;
        }

        private int find(int codepoint) {
            if (this.isUnicode()) return this.characters.find(codepoint);
            if (this.platform != PLATFORM_WINDOWS) return this.characters.find((this.platform == PLATFORM_MACINTOSH && this.encoding == 0) ? MacRoman.encode(codepoint) : codepoint);
            if (this.isSymbol()) return this.characters.find(this.isOldArabic() ? OldArabicEncoding.encode(codepoint, this.windowsCharset) : SYMBOL_AREA | codepoint);
            return (this.charset == null) ? 0 : this.characters.find(this.encode(codepoint));
        }

        /**
         * The code of a character as a number with one or two bytes.
         *
         * @return -1 if the encoding doesn't have the character.
         */
        private int encode(int codepoint) {
            if (codepoint < 128) return codepoint;
            try {
                ByteBuffer bytes = this.charset.newEncoder().encode(CharBuffer.wrap(Character.toChars(codepoint)));
                return switch (bytes.remaining()) {
                    case 1 -> bytes.get() & 0xFF;
                    case 2 -> bytes.getShort() & 0xFFFF;
                    default -> -1;
                };
            } catch (CharacterCodingException | IllegalArgumentException ex) {
                return -1;
            }
        }

    }

}
