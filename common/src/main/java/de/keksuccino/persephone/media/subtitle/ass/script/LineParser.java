package de.keksuccino.persephone.media.subtitle.ass.script;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Compiles the text of an event: splits it into characters, drawings and blocks of tags. Everything that doesn't depend on the time is done after that.
 */
final class LineParser {

    /** More of a text than this doesn't get read. The longest texts of real scripts have less than a tenth of it. */
    private static final int MAX_TEXT_SIZE = 1 << 20;
    private static final int NO_BREAK_SPACE = 0xA0;
    private static final int REPLACEMENT = 0xFFFD;
    /** The wrap style that doesn't wrap anything. It's the only one where {@code \n} is a line break. */
    private static final int NO_WRAPPING = 2;

    private final byte[] data;
    private final int start;
    private final int end;
    private final DrawingCache drawings;
    private final TagParser tags;

    private int[] characters = new int[16];
    private int characterCount;
    /** Index of the first character that isn't part of an item. */
    private int textStart;
    private final List<AssItem> items = new ArrayList<>();
    /** Position of the next closing brace, or {@link #end} if there is none. */
    private int nextBrace = -1;

    private LineParser(AssScript script, byte[] data, int start, int end, int wrapStyle) {
        this.data = data;
        this.start = start;
        this.end = end;
        this.drawings = script.getDrawings();
        this.tags = new TagParser(this, script, data, end, wrapStyle);
    }

    /**
     * @param data UTF-8.
     * @param effect The effect of the event, because it can turn off the wrapping.
     */
    @NotNull
    static AssLine parse(@NotNull AssScript script, byte @NotNull [] data, int start, int end, @Nullable AssEffect effect) {
        int wrapStyle = ((effect != null) && effect.isBanner()) ? NO_WRAPPING : script.getWrapStyle();
        return new LineParser(script, data, start, Math.min(end, start + MAX_TEXT_SIZE), wrapStyle).parse();
    }

    private AssLine parse() {
        int position = this.start;
        while (position < this.end) {
            if ((this.data[position] == '{') && (this.findBrace(position) < this.end)) {
                this.tags.parseBlock(position + 1, this.nextBrace);
                position = this.nextBrace + 1;
            } else if (this.tags.isDrawing()) {
                position = this.readDrawing(position);
            } else {
                position = this.readCharacter(position);
                // An encoded 0 ends the text
                if (position < 0) break;
            }
        }
        this.endText();
        return new AssLine(Arrays.copyOf(this.characters, this.characterCount), this.items.toArray(new AssItem[0]), this.tags.getWrapStyle(), isPlaced(this.data, this.start, this.end), this.tags.isAnimated());
    }

    void add(@NotNull AssTag tag) {
        this.endText();
        this.items.add(tag);
    }

    private int findBrace(int position) {
        if (this.nextBrace < position) {
            int brace = position;
            while ((brace < this.end) && (this.data[brace] != '}')) brace++;
            this.nextBrace = brace;
        }
        return this.nextBrace;
    }

    private void add(int character) {
        if (this.characterCount == this.characters.length) this.characters = Arrays.copyOf(this.characters, this.characterCount * 2);
        this.characters[this.characterCount++] = character;
    }

    private void endText() {
        if (this.characterCount > this.textStart) this.items.add(new AssText(this.textStart, this.characterCount));
        this.textStart = this.characterCount;
    }

    /**
     * Everything up to the next brace is the drawing, also if that one doesn't start a block of tags.
     */
    private int readDrawing(int position) {
        int drawingEnd = position + 1;
        while ((drawingEnd < this.end) && (this.data[drawingEnd] != '{')) drawingEnd++;
        this.endText();
        this.items.add(new AssDrawing(this.characterCount, this.drawings.get(this.data, position, drawingEnd), this.tags.getDrawingScale(), this.tags.getDrawingOffset()));
        this.add(AssLine.DRAWING);
        this.textStart = this.characterCount;
        return drawingEnd;
    }

    /**
     * @return The position of the next one, or -1 if the text ends here.
     */
    private int readCharacter(int position) {
        int first = this.data[position];
        if (first == '\t') {
            this.add(' ');
            return position + 1;
        }
        if (first == '\\') {
            int character = switch ((position + 1 < this.end) ? this.data[position + 1] : 0) {
                case 'N' -> AssLine.LINE_BREAK;
                case 'n' -> (this.tags.getWrapStyle() == NO_WRAPPING) ? AssLine.LINE_BREAK : ' ';
                case 'h' -> NO_BREAK_SPACE;
                case '{' -> '{';
                case '}' -> '}';
                default -> -1;
            };
            if (character >= 0) {
                this.add(character);
                return position + 2;
            }
        }
        if (first >= 0) {
            this.add(first);
            return position + 1;
        }
        return this.readUtf8(position);
    }

    /**
     * Broken bytes count as ISO-8859-1. A sequence needs exactly the right number of bytes, one too many breaks it too.
     */
    private int readUtf8(int position) {
        int first = this.data[position] & 0xFF;
        int length = Integer.numberOfLeadingZeros(~(first << 24));
        int next = position + 1;
        int character = first & (0x7F >> length);
        while ((next < this.end) && ((this.data[next] & 0xC0) == 0x80) && ((next - position) <= length)) character = (character << 6) | (this.data[next++] & 0x3F);
        if ((length < 2) || (length > 5) || ((next - position) != length)) {
            this.add(first);
            return position + 1;
        }
        if (character == 0) return -1;
        boolean surrogate = (character >= Character.MIN_SURROGATE) && (character <= Character.MAX_SURROGATE);
        this.add((surrogate || (character > Character.MAX_CODE_POINT)) ? REPLACEMENT : character);
        return next;
    }

    /**
     * Searches for tags that place the line somewhere. This doesn't need the tags to be valid.
     */
    private static boolean isPlaced(byte[] data, int start, int end) {
        boolean tags = false;
        for (int i = start; i < end; i++) {
            if (!tags) {
                if (data[i] == '\\') {
                    i++;
                } else if (data[i] == '{') {
                    tags = true;
                }
            } else if (data[i] == '}') {
                tags = false;
            } else if ((data[i] == '\\') && ((i + 1) < end)) {
                boolean found = switch (data[i + 1]) {
                    case 'p' -> true;
                    case 'm' -> startsWith(data, i + 1, end, "move");
                    case 'c' -> startsWith(data, i + 1, end, "clip");
                    case 'i' -> startsWith(data, i + 1, end, "iclip");
                    case 'o' -> startsWith(data, i + 1, end, "org");
                    default -> false;
                };
                if (found) return true;
            }
        }
        return false;
    }

    static boolean startsWith(byte @NotNull [] data, int position, int end, @NotNull String name) {
        if ((end - position) < name.length()) return false;
        for (int i = 0; i < name.length(); i++) {
            if (data[position + i] != name.charAt(i)) return false;
        }
        return true;
    }

}
