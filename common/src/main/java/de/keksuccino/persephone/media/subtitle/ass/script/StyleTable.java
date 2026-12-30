package de.keksuccino.persephone.media.subtitle.ass.script;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * All styles of a script, and the reader for them.
 */
final class StyleTable {

    /** Real scripts have up to a few thousand. */
    private static final int MAX_STYLES = 1 << 16;
    private static final String DEFAULT_NAME = "Default";

    private final List<AssStyle> styles = new ArrayList<>();
    /** The last style with every name. The keys are the bytes of the names as ISO-8859-1. */
    private final Map<String, Integer> indexes = new HashMap<>();
    /** The style for everything that has none. */
    private int defaultIndex;
    /** NULL until there is a line for it, or a style without such a line. */
    @Nullable
    private FormatLine format;
    /** The last name that {@link #find} searched for, because most events have the same style as the one before. */
    private byte[] lastName = {};
    private int lastIndex = -1;

    StyleTable() {
        this.styles.add(AssStyle.DEFAULT);
        this.indexes.put(DEFAULT_NAME, 0);
    }

    /**
     * Adds a style and makes it the default one.
     */
    void setDefault(@NotNull AssStyle style) {
        this.defaultIndex = this.styles.size();
        this.indexes.put(DEFAULT_NAME, this.defaultIndex);
        this.styles.add(style);
    }

    /**
     * Adds a style with a name that no other one has.
     */
    void add(@NotNull AssStyle style) {
        this.indexes.put(style.name(), this.styles.size());
        this.styles.add(style);
    }

    int getDefaultIndex() {
        return this.defaultIndex;
    }

    void setFormat(@NotNull FormatLine format) {
        this.format = format;
    }

    /**
     * Reads what comes after {@code Style:}. Fields that are missing have the values that a new {@link StyleBuilder} starts with, which is 0 for most of them, but 100 percent for the scale.
     */
    void readStyle(byte @NotNull [] data, int start, int end, @Nullable ScriptVersion version) {
        if (this.styles.size() >= MAX_STYLES) return;
        if (this.format == null) this.format = (version == ScriptVersion.SSA) ? FormatLine.SSA_STYLES : FormatLine.ASS_STYLES;
        StyleBuilder builder = new StyleBuilder(version);
        FieldReader reader = new FieldReader(data, start, end);
        for (String field : this.format.fields()) {
            if (!reader.next()) break;
            builder.readField(field, reader);
        }
        String key = builder.getKey(DEFAULT_NAME);
        if (key.equals(DEFAULT_NAME)) this.defaultIndex = this.styles.size();
        this.indexes.put(key, this.styles.size());
        this.styles.add(builder.build(DEFAULT_NAME));
        this.lastIndex = -1;
    }

    /**
     * Finds the style of an event. If several have the same name, the last one counts. Styles that come after the event don't exist for it.
     *
     * @param start Start of the name.
     * @return The default style if there is none with this name.
     */
    int find(byte @NotNull [] data, int start, int end) {
        while ((start < end) && (data[start] == '*')) start++;
        if ((this.lastIndex >= 0) && ((end - start) == this.lastName.length) && ScriptReader.startsWith(data, start, end, this.lastName)) return this.lastIndex;
        String name = getKey(data, start, end);
        // Only the name of the default style can be written in any way
        Integer index = this.indexes.get(name.equalsIgnoreCase(DEFAULT_NAME) ? DEFAULT_NAME : name);
        this.lastName = name.getBytes(StandardCharsets.ISO_8859_1);
        this.lastIndex = (index != null) ? index : this.defaultIndex;
        return this.lastIndex;
    }

    /**
     * Finds the style for {@code \r}, where the name has to be exactly the same.
     */
    @Nullable
    AssStyle findExact(byte @NotNull [] data, int start, int end) {
        Integer index = this.indexes.get(getKey(data, start, end));
        return (index != null) ? this.styles.get(index) : null;
    }

    static String getKey(byte @NotNull [] data, int start, int end) {
        return new String(data, start, end - start, StandardCharsets.ISO_8859_1);
    }

    /**
     * If the script has exactly one own style, and its name starts with "Default".
     */
    boolean isOnlyDefault() {
        return (this.styles.size() == 2) && this.styles.get(1).name().startsWith(DEFAULT_NAME);
    }

    @NotNull
    List<AssStyle> getAll() {
        return Collections.unmodifiableList(this.styles);
    }

}
