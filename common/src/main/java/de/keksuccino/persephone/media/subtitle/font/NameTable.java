package de.keksuccino.persephone.media.subtitle.font;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads the names of a font out of its <code>name</code> table.
 */
final class NameTable {

    private static final int PLATFORM_UNICODE = 0;
    private static final int PLATFORM_MACINTOSH = 1;
    private static final int PLATFORM_WINDOWS = 3;
    private static final int FAMILY = 1;
    private static final int FULL_NAME = 4;
    private static final int POSTSCRIPT_NAME = 6;
    private static final int TYPOGRAPHIC_FAMILY = 16;
    private static final int WINDOWS_SYMBOL = 0;
    private static final int WINDOWS_UNICODE_BMP = 1;
    private static final int WINDOWS_ENGLISH_US = 0x409;
    /** A few broken fonts have thousands of copies of the same name. */
    private static final int MAX_NAMES = 100;
    /** Real fonts have up to about 1300 records, most of them for something else than names. */
    private static final int MAX_RECORDS = 10_000;
    /** In bytes. Real names have less than 100. */
    private static final int MAX_NAME_LENGTH = 1024;
    /** Encodings of the Macintosh platform that aren't Mac Roman, by their number. The ones without a name can't get read. */
    private static final String[] MACINTOSH_CHARSETS = {null, "x-MacJapanese", "Big5", "EUC-KR", "x-MacArabic", "x-MacHebrew", "x-MacGreek", "x-MacCyrillic"};
    private static final int MACINTOSH_SIMPLIFIED_CHINESE = 25;

    private final FontTable table;
    private final int storage;
    private final int count;

    private NameTable(@NotNull FontTable table) {
        this.table = table;
        this.storage = table.u16(4);
        this.count = Math.min(Math.min(table.u16(2), MAX_RECORDS), Math.max(0, table.length() - 6) / 12);
    }

    /**
     * Names for Windows are the ones that count, because all renderers use them. Only fonts without them get the names for other systems.
     */
    @NotNull
    static FontNames read(@NotNull FontTable table) {
        NameTable names = new NameTable(table);
        List<String> families = new ArrayList<>(2);
        List<String> fullNames = new ArrayList<>(2);
        names.collect(true, FAMILY, families);
        names.collect(true, FULL_NAME, fullNames);
        List<String> otherFamilies = new ArrayList<>(2);
        names.collect(false, TYPOGRAPHIC_FAMILY, otherFamilies);
        names.collect(false, FAMILY, otherFamilies);
        if (families.isEmpty()) {
            families.addAll(otherFamilies);
            names.collect(false, FULL_NAME, fullNames);
        }
        otherFamilies.removeAll(families);
        return new FontNames(List.copyOf(families), List.copyOf(otherFamilies), List.copyOf(fullNames), names.findPostScriptName());
    }

    private void collect(boolean windows, int id, @NotNull List<String> target) {
        for (int i = 0; i < this.count && target.size() < MAX_NAMES; i++) {
            int record = 6 + i * 12;
            if (this.table.u16(record + 6) != id || windows && this.table.u16(record) != PLATFORM_WINDOWS) continue;
            String name = this.decode(record);
            if (name != null && !name.isEmpty() && !target.contains(name)) target.add(name);
        }
    }

    @Nullable
    private String decode(int record) {
        int length = this.table.u16(record + 8);
        int start = this.storage + this.table.u16(record + 10);
        if (length > MAX_NAME_LENGTH || start + length > this.table.length()) return null;
        int platform = this.table.u16(record);
        if (platform == PLATFORM_WINDOWS || platform == PLATFORM_UNICODE) return cutAtZero(new String(this.table.getData(), start, length & ~1, StandardCharsets.UTF_16BE));
        if (platform != PLATFORM_MACINTOSH) return null;
        int encoding = this.table.u16(record + 2);
        if (encoding == 0) return cutAtZero(MacRoman.decode(this.table.getData(), start, length));
        String charset = (encoding == MACINTOSH_SIMPLIFIED_CHINESE) ? "GB2312" : (encoding < MACINTOSH_CHARSETS.length) ? MACINTOSH_CHARSETS[encoding] : null;
        // Small Java installations don't have all of them
        if (charset == null || !Charset.isSupported(charset)) return null;
        return cutAtZero(new String(this.table.getData(), start, length, Charset.forName(charset)));
    }

    @NotNull
    private static String cutAtZero(@NotNull String name) {
        int end = name.indexOf('\0');
        return (end < 0) ? name : name.substring(0, end);
    }

    /**
     * The first name for Windows counts, or the one in American English if there are several. Without one, it's the English one for Macintosh.
     */
    @Nullable
    private String findPostScriptName() {
        int windows = -1;
        int macintosh = -1;
        for (int i = 0; i < this.count; i++) {
            int record = 6 + i * 12;
            if (this.table.u16(record + 6) != POSTSCRIPT_NAME || this.table.u16(record + 8) == 0) continue;
            int platform = this.table.u16(record);
            int encoding = this.table.u16(record + 2);
            int language = this.table.u16(record + 4);
            if (platform == PLATFORM_WINDOWS && (encoding == WINDOWS_SYMBOL || encoding == WINDOWS_UNICODE_BMP) && (windows < 0 || language == WINDOWS_ENGLISH_US)) windows = record;
            if (platform == PLATFORM_MACINTOSH && encoding == 0 && (macintosh < 0 || language == 0)) macintosh = record;
        }
        String name = this.decodePostScriptName(windows);
        return (name == null) ? this.decodePostScriptName(macintosh) : name;
    }

    /**
     * Only some ASCII characters are allowed. All others, like spaces, don't belong to the name.
     *
     * @return NULL if nothing is left, or if there is no such record.
     */
    @Nullable
    private String decodePostScriptName(int record) {
        String name = (record < 0) ? null : this.decode(record);
        if (name == null) return null;
        StringBuilder result = new StringBuilder(name.length());
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c > ' ' && c <= '~' && "[]{}()<>/%".indexOf(c) < 0) result.append(c);
        }
        return result.isEmpty() ? null : result.toString();
    }

}
