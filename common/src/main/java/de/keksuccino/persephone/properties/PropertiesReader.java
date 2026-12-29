package de.keksuccino.persephone.properties;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads one text with properties, line by line, see {@link PropertiesParser}.
 *
 * <p><b>Fragile:</b> Mods save files of their users in this format, and every file has to load exactly the same way in all versions of Persephone, also if it's broken. So the order of the checks in
 * {@link #readLine(int, int)} and the rules for spaces must never change. The kind of a line only depends on its characters that are no spaces, so {@code "t y p e=x"} is a valid type.</p>
 */
final class PropertiesReader {

    private final String text;
    private final List<PropertyContainer> containers = new ArrayList<>();
    @Nullable
    private String type;
    @Nullable
    private PropertyContainer openContainer;
    private boolean damaged;

    PropertiesReader(@NotNull String text) {
        // Does nothing if there is no such line break. "\r\n" becomes an extra empty line, which gets ignored.
        this.text = text.replace('\r', '\n');
    }

    /**
     * @return NULL if there is no type, or if there is a container that starts without any name
     */
    @Nullable
    PropertyContainerSet read() {
        int length = this.text.length();
        int lineStart = 0;
        while (lineStart < length) {
            int lineEnd = this.text.indexOf('\n', lineStart);
            if (lineEnd < 0) lineEnd = length;
            if (!this.readLine(lineStart, lineEnd)) {
                this.damaged = true;
                return null;
            }
            lineStart = lineEnd + 1;
        }
        if ((this.type == null) || this.type.isEmpty() || (this.openContainer != null)) this.damaged = true;
        if (this.type == null) return null;
        PropertyContainerSet set = new PropertyContainerSet(this.type);
        this.containers.forEach(set::putContainer);
        return set;
    }

    /**
     * If a bracket is missing or in the wrong place, or the type is missing. Only known after {@link #read()}.
     */
    boolean isDamaged() {
        return this.damaged;
    }

    /**
     * @return If the text is still readable. The only thing that makes a whole text unreadable is a line that only has opening brackets.
     */
    private boolean readLine(int lineStart, int lineEnd) {
        int start = lineStart;
        int end = lineEnd;
        while ((start < end) && PropertyValueFormat.isSpace(this.text.charAt(start))) start++;
        while ((start < end) && PropertyValueFormat.isSpace(this.text.charAt(end - 1))) end--;
        if (start == end) return true;
        int separator = this.text.indexOf('=', start, end);
        // Without an open container, the only lines with a separator that matter are the ones with the type
        if ((this.openContainer == null) && (separator >= 0) && this.withoutSpaces(start, separator).equals("type")) {
            this.type = this.withoutSpaces(separator + 1, end);
            return true;
        }
        if (this.text.charAt(end - 1) == '{') return this.openContainer(start, end);
        if (this.text.charAt(start) == '}') {
            if (this.openContainer != null) {
                this.containers.add(this.openContainer);
                this.openContainer = null;
                return true;
            }
            this.damaged = true;
        }
        if ((this.openContainer != null) && (separator >= 0)) {
            int valueStart = separator + 1;
            // Only the one space that belongs to the format, all other spaces belong to the value
            if ((valueStart < lineEnd) && (this.text.charAt(valueStart) == ' ')) valueStart++;
            this.openContainer.putNormalizedProperty(this.withoutSpaces(start, separator), PropertyValueFormat.read(this.text.substring(valueStart, lineEnd)));
        }
        return true;
    }

    private boolean openContainer(int start, int end) {
        String line = this.withoutSpaces(start, end);
        String containerType = line.substring(0, line.indexOf('{'));
        if (containerType.isEmpty() && line.chars().allMatch(character -> character == '{')) return false;
        if (this.openContainer != null) {
            this.containers.add(this.openContainer);
            this.damaged = true;
        }
        this.openContainer = new PropertyContainer(containerType);
        return true;
    }

    @NotNull
    private String withoutSpaces(int start, int end) {
        while ((start < end) && PropertyValueFormat.isSpace(this.text.charAt(start))) start++;
        while ((start < end) && PropertyValueFormat.isSpace(this.text.charAt(end - 1))) end--;
        for (int i = start; i < end; i++) {
            if (PropertyValueFormat.isSpace(this.text.charAt(i))) return this.removeInnerSpaces(start, end);
        }
        return this.text.substring(start, end);
    }

    @NotNull
    private String removeInnerSpaces(int start, int end) {
        StringBuilder result = new StringBuilder(end - start);
        for (int i = start; i < end; i++) {
            char character = this.text.charAt(i);
            if (!PropertyValueFormat.isSpace(character)) result.append(character);
        }
        return result.toString();
    }

}
