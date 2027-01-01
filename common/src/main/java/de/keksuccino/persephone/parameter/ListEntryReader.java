package de.keksuccino.persephone.parameter;

import org.jetbrains.annotations.NotNull;

/**
 * Goes through the entries of a {@linkplain Parameter#isList() list}, like {@code 1, 15}. This is the only place that reads them, and {@link ParameterSyntax#writeList(String...)} writes them. Starts in
 * front of the first entry, so {@link #next()} has to get called before everything else.
 *
 * <p>Conditions read lists in every frame, so this only creates a new text for an entry if {@link #get()} gets called.</p>
 */
final class ListEntryReader {

    private static final char SEPARATOR = ',';

    private final String list;
    private int entryStart = 0;
    private int entryEnd = 0;
    private int nextStart = 0;

    ListEntryReader(@NotNull String list) {
        this.list = list;
    }

    /**
     * If the text can be an entry. There is no way to escape separators, and empty entries get ignored.
     */
    static boolean canBeEntry(@NotNull String text) {
        return (text.indexOf(SEPARATOR) < 0) && !text.isBlank();
    }

    /**
     * Goes to the next entry that isn't empty.
     *
     * @return If there is one.
     */
    boolean next() {
        int length = this.list.length();
        while (this.nextStart < length) {
            int start = this.nextStart;
            int end = this.list.indexOf(SEPARATOR, start);
            if (end < 0) end = length;
            this.nextStart = end + 1;
            while ((start < end) && Character.isWhitespace(this.list.charAt(start))) start++;
            while ((start < end) && Character.isWhitespace(this.list.charAt(end - 1))) end--;
            if (start == end) continue;
            this.entryStart = start;
            this.entryEnd = end;
            return true;
        }
        return false;
    }

    /**
     * @return The current entry, without whitespace around it.
     */
    @NotNull
    String get() {
        return this.list.substring(this.entryStart, this.entryEnd);
    }

    /**
     * If the current entry is the same as the text. Faster than comparing it with {@link #get()}.
     */
    boolean matches(@NotNull String text, boolean ignoreCase) {
        int length = this.entryEnd - this.entryStart;
        return (text.length() == length) && this.list.regionMatches(ignoreCase, this.entryStart, text, 0, length);
    }

}
