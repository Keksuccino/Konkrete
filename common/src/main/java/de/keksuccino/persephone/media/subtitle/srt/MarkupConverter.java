package de.keksuccino.persephone.media.subtitle.srt;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Turns the text of one subtitle into the text of a script event. There is no specification for the markup in SubRip files. Common players know a few HTML tags and the tags of scripts, and people use both.<br><br>
 *
 * HTML tags can overlap, so {@code <b><i>a</b>b</i>} works like it looks. Unknown ones get removed. What only looks a bit like a tag, for example a heart or an email address, stays as text.
 */
final class MarkupConverter {

    /** More open tags than this don't make sense. */
    private static final int MAX_DEPTH = 64;
    private static final int MAX_ENTITY_LENGTH = 10;
    private static final Charset WINDOWS_1252 = Charset.forName("windows-1252");
    /** The sizes 1 to 7 of HTML, relative to the normal size, which is 3. */
    private static final double[] HTML_SIZES = {0.625, 0.8125, 1.0, 1.125, 1.5, 2.0, 3.0};
    /** Invisible. Keeps a backslash from changing the meaning of a brace after it. */
    private static final String SEPARATOR = "\u2060";

    private final byte[] data;
    private int position;
    private final int end;
    /** Size of the normal text in units of the script. */
    private final double normalSize;
    private final ByteArrayOutputStream target;
    private int lastByte;
    private final List<Element> openElements = new ArrayList<>();

    private MarkupConverter(byte[] data, int start, int end, double normalSize) {
        this.data = data;
        this.position = start;
        this.end = end;
        this.normalSize = normalSize;
        this.target = new ByteArrayOutputStream((end - start) + 32);
    }

    /**
     * @param data UTF-8. Empty lines at the start and the end are allowed.
     * @param prefix Tags that belong in front of the text.
     * @param normalSize Size of the normal text in units of the script.
     * @return Empty if there is nothing to see.
     */
    static byte @NotNull [] convert(byte @NotNull [] data, int start, int end, @NotNull String prefix, double normalSize) {
        while ((start < end) && isSpace(data[start])) start++;
        while ((end > start) && isSpace(data[end - 1])) end--;
        if (start == end) return new byte[0];
        MarkupConverter converter = new MarkupConverter(data, start, end, normalSize);
        converter.writeText(prefix);
        while (converter.position < end) converter.convertNext();
        return converter.target.toByteArray();
    }

    private static boolean isSpace(byte character) {
        return (character == ' ') || ((character >= '\t') && (character <= '\r'));
    }

    private void write(int character) {
        this.target.write(character);
        this.lastByte = character;
    }

    private void writeText(String text) {
        for (byte character : text.getBytes(StandardCharsets.UTF_8)) this.write(character);
    }

    private void writeTag(String tag) {
        if (this.lastByte == '\\') this.writeText(SEPARATOR);
        this.writeText("{\\" + tag + "}");
    }

    private void convertNext() {
        int character = this.data[this.position];
        boolean converted = switch (character) {
            case '\r', '\n' -> this.convertLineBreak();
            case '{' -> this.convertBrace();
            case '<' -> this.convertTag();
            case '&' -> this.convertEntity();
            case '\\' -> this.convertEscape();
            default -> false;
        };
        if (converted) return;
        if (character == '{') {
            this.writeBrace();
        } else {
            this.write(character);
        }
        this.position++;
    }

    /**
     * An opening brace that is part of the text.
     */
    private void writeBrace() {
        if (this.lastByte == '\\') this.writeText(SEPARATOR);
        this.writeText("\\{");
    }

    /**
     * Empty lines don't count, because players don't show them.
     */
    private boolean convertLineBreak() {
        while (isSpace(this.data[this.position]) && this.isBlankUntilLineBreak(this.position)) this.position = this.findLineBreak(this.position) + 1;
        this.writeText("\\N");
        return true;
    }

    private int findLineBreak(int position) {
        while ((this.data[position] != '\n') && (this.data[position] != '\r')) position++;
        return position;
    }

    private boolean isBlankUntilLineBreak(int position) {
        while ((this.data[position] == ' ') || (this.data[position] == '\t')) position++;
        return (this.data[position] == '\n') || (this.data[position] == '\r');
    }

    /**
     * Blocks with a backslash have the tags of scripts, which stay like they are. Tags of MicroDVD files are blocks with one letter and a colon, and get removed, like empty ones. Everything else in braces is text, although it would be a comment in
     * a script.
     */
    private boolean convertBrace() {
        int brace = this.position + 1;
        while ((brace < this.end) && (this.data[brace] != '}') && (this.data[brace] != '{') && (this.data[brace] != '\n') && (this.data[brace] != '\r')) brace++;
        if ((brace >= this.end) || (this.data[brace] != '}')) return false;
        if (this.data[this.position + 1] == '\\') {
            if (this.lastByte == '\\') this.writeText(SEPARATOR);
            for (int i = this.position; i <= brace; i++) this.write(this.data[i]);
        } else if ((brace > (this.position + 1)) && (!isLetter(this.data[this.position + 1]) || (this.data[this.position + 2] != ':'))) {
            return false;
        }
        this.position = brace + 1;
        return true;
    }

    /**
     * Braces with a backslash in front of them are text in scripts too.
     */
    private boolean convertEscape() {
        int next = ((this.position + 1) < this.end) ? this.data[this.position + 1] : 0;
        if ((next != '{') && (next != '}')) return false;
        this.write('\\');
        this.write(next);
        this.position += 2;
        return true;
    }

    private static boolean isLetter(int character) {
        return ((character | 0x20) >= 'a') && ((character | 0x20) <= 'z');
    }

    /**
     * Characters like {@code &amp;}.
     */
    private boolean convertEntity() {
        int semicolon = this.position + 1;
        while ((semicolon < this.end) && (this.data[semicolon] != ';') && ((semicolon - this.position) < MAX_ENTITY_LENGTH)) semicolon++;
        if ((semicolon >= this.end) || (this.data[semicolon] != ';')) return false;
        String name = new String(this.data, this.position + 1, semicolon - this.position - 1, StandardCharsets.ISO_8859_1);
        int character = switch (name) {
            case "amp" -> '&';
            case "lt" -> '<';
            case "gt" -> '>';
            case "quot" -> '"';
            case "apos" -> '\'';
            case "nbsp" -> 0xA0;
            case "lrm" -> 0x200E;
            case "rlm" -> 0x200F;
            default -> parseCharacterNumber(name);
        };
        if (character <= 0) return false;
        if (character == '{') {
            this.writeBrace();
        } else {
            this.writeText(Character.toString(character));
        }
        this.position = semicolon + 1;
        return true;
    }

    /**
     * @param name Like {@code #39} or {@code #x27}.
     * @return 0 if it isn't a character that can be part of a text.
     */
    private static int parseCharacterNumber(String name) {
        if (!name.startsWith("#")) return 0;
        boolean hexadecimal = name.startsWith("#x") || name.startsWith("#X");
        try {
            int character = Integer.parseInt(name.substring(hexadecimal ? 2 : 1), hexadecimal ? 16 : 10);
            // These would be control characters, but HTML has the ones of Windows-1252 there
            if ((character >= 0x80) && (character <= 0x9F)) return new String(new byte[] {(byte) character}, WINDOWS_1252).charAt(0);
            return ((character >= ' ') && (character <= Character.MAX_CODE_POINT) && ((character < Character.MIN_SURROGATE) || (character > Character.MAX_SURROGATE))) ? character : 0;
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    /**
     * A tag is a name with letters, digits and underscores directly behind the bracket, and maybe attributes after a space. Known tags can also have spaces in front of their name.
     */
    private boolean convertTag() {
        int tagEnd = this.position + 1;
        while ((tagEnd < this.end) && (this.data[tagEnd] != '>') && (this.data[tagEnd] != '<')) tagEnd++;
        if ((tagEnd >= this.end) || (this.data[tagEnd] != '>')) return false;
        int start = skipSpaces(this.data, this.position + 1, tagEnd);
        boolean spaced = start > (this.position + 1);
        boolean closing = (start < tagEnd) && (this.data[start] == '/');
        if (closing) start = skipSpaces(this.data, start + 1, tagEnd);
        int nameEnd = start;
        while ((nameEnd < tagEnd) && (isLetter(this.data[nameEnd]) || (this.data[nameEnd] == '_') || ((nameEnd > start) && (this.data[nameEnd] >= '0') && (this.data[nameEnd] <= '9')))) nameEnd++;
        if (nameEnd == start) return false;
        if ((nameEnd < tagEnd) && !isSpace(this.data[nameEnd]) && (this.data[nameEnd] != '/')) return false;
        String name = new String(this.data, start, nameEnd - start, StandardCharsets.ISO_8859_1).toLowerCase(Locale.ROOT);
        Type type = Type.of(name);
        // "a < b and c > d" is no tag, but "< b >" is one
        if (spaced && ((type == null) || ((type != Type.FONT) && (skipSpaces(this.data, nameEnd, tagEnd) < tagEnd)))) return false;
        if (name.equals("br")) {
            this.writeText("\\N");
        } else if (type != null) {
            if (closing) {
                this.close(type);
            } else if (this.data[tagEnd - 1] != '/') {
                this.open((type == Type.FONT) ? this.readFont(nameEnd, tagEnd) : new Element(type, null, null, null));
            }
        }
        this.position = tagEnd + 1;
        return true;
    }

    private static int skipSpaces(byte[] data, int position, int end) {
        while ((position < end) && isSpace(data[position])) position++;
        return position;
    }

    private void open(Element element) {
        if (this.openElements.size() == MAX_DEPTH) return;
        this.openElements.add(element);
        if (element.type != Type.FONT) this.writeTag(element.type.tag + "1");
        if (element.color != null) this.writeTag(element.color);
        if (element.size != null) this.writeTag(element.size);
        if (element.face != null) this.writeTag(element.face);
    }

    /**
     * Closes the last open tag of this type. Everything goes back to what the other open tags want, or to the style.
     */
    private void close(Type type) {
        int index = this.openElements.size() - 1;
        while ((index >= 0) && (this.openElements.get(index).type != type)) index--;
        if (index < 0) return;
        Element closed = this.openElements.remove(index);
        String color = null;
        String size = null;
        String face = null;
        boolean open = false;
        for (Element element : this.openElements) {
            open |= element.type == type;
            if (element.color != null) color = element.color;
            if (element.size != null) size = element.size;
            if (element.face != null) face = element.face;
        }
        if ((type != Type.FONT) && !open) this.writeTag(type.tag);
        if (closed.color != null) this.writeTag((color != null) ? color : "c");
        if (closed.size != null) this.writeTag((size != null) ? size : "fs");
        if (closed.face != null) this.writeTag((face != null) ? face : "fn");
    }

    /**
     * Reads the attributes of a font tag. The quotes around the values can be missing.
     */
    private Element readFont(int position, int end) {
        String color = null;
        String size = null;
        String face = null;
        while (true) {
            position = skipSpaces(this.data, position, end);
            int nameEnd = position;
            while ((nameEnd < end) && isLetter(this.data[nameEnd])) nameEnd++;
            if (nameEnd == end) break;
            int separator = skipSpaces(this.data, nameEnd, end);
            if ((nameEnd == position) || (separator == end) || (this.data[separator] != '=')) {
                position = Math.max(nameEnd, position + 1);
                continue;
            }
            String name = new String(this.data, position, nameEnd - position, StandardCharsets.ISO_8859_1).toLowerCase(Locale.ROOT);
            int start = skipSpaces(this.data, separator + 1, end);
            boolean quoted = (start < end) && ((this.data[start] == '"') || (this.data[start] == '\''));
            int valueEnd = quoted ? (start + 1) : start;
            while ((valueEnd < end) && (quoted ? (this.data[valueEnd] != this.data[start]) : !isSpace(this.data[valueEnd]))) valueEnd++;
            if (quoted) start++;
            String value = new String(this.data, start, valueEnd - start, StandardCharsets.UTF_8).trim();
            switch (name) {
                case "color" -> color = convertColor(value, color);
                case "size" -> size = this.convertSize(value, size);
                // These characters have a meaning in tags
                case "face" -> face = (value.isEmpty() || (value.indexOf('\\') >= 0) || (value.indexOf('}') >= 0) || (value.indexOf('(') >= 0)) ? face : ("fn" + value);
                default -> {
                }
            }
            position = Math.min(valueEnd + 1, end);
        }
        return new Element(Type.FONT, color, size, face);
    }

    @Nullable
    private static String convertColor(String value, @Nullable String previous) {
        int color = HtmlColors.parse(value);
        // Scripts have red in the lowest byte
        return (color == HtmlColors.NONE) ? previous : String.format(Locale.ROOT, "c&H%06X&", Integer.reverseBytes(color) >>> 8);
    }

    /**
     * Sizes from 1 to 7 and the ones with a sign are the ones of HTML. Larger ones are units of the script.
     */
    @Nullable
    private String convertSize(String value, @Nullable String previous) {
        int digits = (value.startsWith("+") || value.startsWith("-")) ? 1 : 0;
        int size = 0;
        int position = digits;
        for (; (position < value.length()) && (value.charAt(position) >= '0') && (value.charAt(position) <= '9') && (size < 1000); position++) size = (size * 10) + (value.charAt(position) - '0');
        if (position == digits) return previous;
        if (digits > 0) size = Math.max(1, Math.min(HTML_SIZES.length, value.startsWith("-") ? (3 - size) : (3 + size)));
        if (size == 0) return previous;
        if (size > HTML_SIZES.length) return "fs" + size;
        return "fs" + (Math.round(this.normalSize * HTML_SIZES[size - 1] * 100.0) / 100.0);
    }

    /**
     * The HTML tags that change how the text looks.
     */
    private enum Type {

        BOLD("b"),
        ITALIC("i"),
        UNDERLINE("u"),
        STRIKEOUT("s"),
        FONT("");

        /** The name of the tag in scripts. */
        private final String tag;

        Type(String tag) {
            this.tag = tag;
        }

        @Nullable
        private static Type of(String name) {
            return switch (name) {
                case "b", "strong" -> BOLD;
                case "i", "em" -> ITALIC;
                case "u" -> UNDERLINE;
                case "s", "strike", "del" -> STRIKEOUT;
                case "font" -> FONT;
                default -> null;
            };
        }

    }

    /**
     * An open tag. The color, size and face are complete script tags without the backslash, and NULL if the tag doesn't change them.
     */
    private record Element(@NotNull Type type, @Nullable String color, @Nullable String size, @Nullable String face) {
    }

}
