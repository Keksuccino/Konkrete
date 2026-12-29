package de.keksuccino.persephone.parameter;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * How the entries of a {@link ParameterType#KEY_VALUE_LIST} look, for example {@code 1:first,2:second}.
 *
 * <p>Whitespace around keys and values gets ignored. Values can have the key separator in them, but nothing can have the entry separator in it. Entries without a key separator get left out.</p>
 *
 * @param entrySeparator Stands between two entries.
 * @param keySeparator Stands between the key and the value of an entry.
 */
public record KeyValueListFormat(@NotNull String entrySeparator, @NotNull String keySeparator) {

    public KeyValueListFormat {
        if (entrySeparator.isEmpty() || keySeparator.isEmpty()) throw new IllegalArgumentException("Separators can't be empty");
        if (keySeparator.contains(entrySeparator)) throw new IllegalArgumentException("The key separator can't contain the entry separator, because every key would end the entry");
    }

    /**
     * @return The value of the first entry with that key, or NULL if there is none. Faster than {@link #parse(String)}, because it only reads the list until it finds the key.
     */
    @Nullable
    public String find(@NotNull String list, @NotNull String key) {
        int start = 0;
        while (start < list.length()) {
            int end = this.findEntryEnd(list, start);
            int separator = this.findKeySeparator(list, start, end);
            if ((separator >= 0) && list.substring(start, separator).trim().equals(key)) return list.substring(separator + this.keySeparator.length(), end).trim();
            start = end + this.entrySeparator.length();
        }
        return null;
    }

    /**
     * @return A new list with all entries. The same key can exist more than once.
     */
    @NotNull
    public List<Map.Entry<String, String>> parse(@NotNull String list) {
        List<Map.Entry<String, String>> entries = new ArrayList<>();
        int start = 0;
        while (start < list.length()) {
            int end = this.findEntryEnd(list, start);
            int separator = this.findKeySeparator(list, start, end);
            if (separator >= 0) entries.add(Map.entry(list.substring(start, separator).trim(), list.substring(separator + this.keySeparator.length(), end).trim()));
            start = end + this.entrySeparator.length();
        }
        return entries;
    }

    /**
     * The opposite of {@link #parse(String)}.
     *
     * @throws IllegalArgumentException If one of the entries can't stand in a list, see {@link #canWrite(String, String)}.
     */
    @NotNull
    public String write(@NotNull Iterable<Map.Entry<String, String>> entries) {
        StringBuilder list = new StringBuilder();
        for (Map.Entry<String, String> entry : entries) {
            if (!this.canWrite(entry.getKey(), entry.getValue())) throw new IllegalArgumentException("The entry '" + entry.getKey() + "' with the value '" + entry.getValue() + "' can't have separators in it");
            if (!list.isEmpty()) list.append(this.entrySeparator);
            list.append(entry.getKey()).append(this.keySeparator).append(entry.getValue());
        }
        return list.toString();
    }

    /**
     * If the entry would still be the same after reading it again, except for whitespace around the key and the value. There is no way to escape separators, so keys can't have any of them, and values can't have the entry separator.
     */
    public boolean canWrite(@NotNull String key, @NotNull String value) {
        // Reading it again also finds separators that only exist where two parts meet, like a value that ends with the first half of one
        List<Map.Entry<String, String>> entries = this.parse(key + this.keySeparator + value + this.entrySeparator);
        return (entries.size() == 1) && entries.getFirst().equals(Map.entry(key.trim(), value.trim()));
    }

    private int findEntryEnd(@NotNull String list, int start) {
        int end = list.indexOf(this.entrySeparator, start);
        return (end >= 0) ? end : list.length();
    }

    private int findKeySeparator(@NotNull String list, int start, int end) {
        // Must not search behind the end, or long lists without key separators would get searched completely for every entry
        return list.indexOf(this.keySeparator, start, end);
    }

}
