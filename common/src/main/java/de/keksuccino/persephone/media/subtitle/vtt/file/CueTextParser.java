package de.keksuccino.persephone.media.subtitle.vtt.file;

import de.keksuccino.persephone.media.subtitle.vtt.file.CueNode.Type;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Turns the text of a cue into a tree of {@link CueNode}s (section 6.4 of the specification). There are no mistakes: every text gives a tree, and what makes no sense gets ignored. A closing tag only counts if it belongs to the
 * innermost open one, and what is still open at the end closes itself.
 */
final class CueTextParser {

    /** More tags inside of each other than this don't make sense, but they would need a deep recursion. The inner ones are missing then, but their text isn't. */
    private static final int MAX_DEPTH = 64;
    /** The same for all tags of a cue together. Karaoke needs one for every syllable. */
    private static final int MAX_ELEMENTS = 4096;

    private final String text;
    private int position;
    private final CharacterReferences references = new CharacterReferences();
    private final StringBuilder buffer = new StringBuilder();
    private int elementCount;
    private int depth;
    /** How many tags are open that didn't get a node, because there are too many. */
    private int ignoredDepth;
    private CueNode current;

    private CueTextParser(@NotNull String text, @NotNull String language) {
        this.text = text;
        this.current = this.createNode(Type.ROOT, "", List.of(), language, null);
    }

    /**
     * @param text With line feeds as line breaks.
     * @param language Of the subtitle track. Empty if it's unknown.
     * @return The root.
     */
    @NotNull
    static CueNode parse(@NotNull String text, @NotNull String language) {
        CueTextParser parser = new CueTextParser(text, language);
        CueNode root = parser.current;
        while (parser.position < text.length()) {
            if (text.charAt(parser.position) == '<') {
                parser.readTag();
            } else {
                parser.readText();
            }
        }
        root.resolveTimes();
        return root;
    }

    @NotNull
    private CueNode createNode(@NotNull Type type, @NotNull String value, @NotNull List<String> classes, @NotNull String language, @Nullable CueNode parent) {
        return new CueNode(type, value, classes, language, 0L, parent, this.elementCount++);
    }

    private void readText() {
        this.buffer.setLength(0);
        while ((this.position < this.text.length()) && (this.text.charAt(this.position) != '<')) this.readCharacter(CharacterReferences.NO_CHARACTER);
        new CueNode(Type.TEXT, this.buffer.toString(), List.of(), this.current.getLanguage(), 0L, this.current, -1);
    }

    /**
     * Adds the next character or reference to the buffer.
     */
    private void readCharacter(int terminator) {
        char character = this.text.charAt(this.position);
        String reference = (character == '&') ? this.references.read(this.text, this.position, terminator) : null;
        if (reference != null) {
            this.buffer.append(reference);
            this.position = this.references.getEnd();
        } else {
            this.buffer.append(character);
            this.position++;
        }
    }

    /**
     * The first character behind the bracket decides what it is.
     */
    private void readTag() {
        this.position++;
        char first = (this.position < this.text.length()) ? this.text.charAt(this.position) : '>';
        if (first == '/') {
            this.position++;
            this.closeTag(this.readUntilBracket());
        } else if ((first >= '0') && (first <= '9')) {
            this.addTimestamp(this.readUntilBracket());
        } else {
            this.openTag();
        }
    }

    @NotNull
    private String readUntilBracket() {
        int end = this.text.indexOf('>', this.position);
        String content = this.text.substring(this.position, (end < 0) ? this.text.length() : end);
        this.position = (end < 0) ? this.text.length() : (end + 1);
        return content;
    }

    private void addTimestamp(@NotNull String text) {
        TimestampReader reader = new TimestampReader(text);
        long time = reader.readTimestamp();
        if ((time == TimestampReader.NONE) || (reader.getPosition() != text.length())) return;
        new CueNode(Type.TIMESTAMP, "", List.of(), this.current.getLanguage(), time, this.current, -1);
    }

    /**
     * Reads a tag like {@code <v.loud.first Kathryn>}: its name, its classes, and a text behind a space.
     */
    private void openTag() {
        String name = this.readName();
        List<String> classes = List.of();
        while (this.peek() == '.') {
            this.position++;
            String className = this.readName();
            if (className.isEmpty()) continue;
            if (classes.isEmpty()) classes = new ArrayList<>(2);
            classes.add(className);
        }
        String annotation = this.readAnnotation();
        Type type = Type.ofTag(name);
        if ((type == null) || ((type == Type.RUBY_TEXT) && (this.current.getType() != Type.RUBY))) return;
        if ((this.depth == MAX_DEPTH) || (this.elementCount == MAX_ELEMENTS)) {
            this.ignoredDepth++;
            return;
        }
        this.depth++;
        String language = (type == Type.LANGUAGE) ? annotation : this.current.getLanguage();
        this.current = this.createNode(type, (type == Type.VOICE) ? annotation : "", classes, language, this.current);
    }

    private int peek() {
        return (this.position < this.text.length()) ? this.text.charAt(this.position) : 0;
    }

    /**
     * Reads the name of a tag or a class.
     */
    @NotNull
    private String readName() {
        int start = this.position;
        while (this.position < this.text.length()) {
            char character = this.text.charAt(this.position);
            if ((character == '.') || (character == '>') || TimestampReader.isSpace(character)) break;
            this.position++;
        }
        return this.text.substring(start, this.position);
    }

    /**
     * Reads everything up to the bracket. Several spaces in a row become one.
     */
    @NotNull
    private String readAnnotation() {
        this.buffer.setLength(0);
        while ((this.position < this.text.length()) && (this.text.charAt(this.position) != '>')) this.readCharacter('>');
        this.position = Math.min(this.position + 1, this.text.length());
        StringBuilder annotation = new StringBuilder(this.buffer.length());
        boolean space = false;
        for (int i = 0; i < this.buffer.length(); i++) {
            char character = this.buffer.charAt(i);
            if (TimestampReader.isSpace(character)) {
                space = !annotation.isEmpty();
                continue;
            }
            if (space) annotation.append(' ');
            space = false;
            annotation.append(character);
        }
        return annotation.toString();
    }

    private void closeTag(@NotNull String name) {
        Type type = Type.ofTag(name);
        if (type == null) return;
        if (this.ignoredDepth > 0) {
            this.ignoredDepth--;
            return;
        }
        boolean closesBoth = (type == Type.RUBY) && (this.current.getType() == Type.RUBY_TEXT);
        if ((type != this.current.getType()) && !closesBoth) return;
        this.closeCurrent();
        if (closesBoth) this.closeCurrent();
    }

    private void closeCurrent() {
        this.current = this.current.getParent();
        this.depth--;
    }

}
