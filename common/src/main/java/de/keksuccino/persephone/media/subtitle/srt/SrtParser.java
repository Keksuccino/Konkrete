package de.keksuccino.persephone.media.subtitle.srt;

import de.keksuccino.persephone.media.subtitle.ass.script.AssScript;
import de.keksuccino.persephone.media.subtitle.ass.script.AssStyle;
import de.keksuccino.persephone.media.subtitle.ass.script.TextDecoder;
import org.jetbrains.annotations.NotNull;

/**
 * Turns SubRip subtitles into a script, with the formatting that common players support: {@code <b>}, {@code <i>}, {@code <u>}, {@code <s>}, {@code <font>}, and also the tags of ASS subtitles.<br><br>
 *
 * A file is a list of subtitles: a number, a line with the times, the text, and an empty line. Only the line with the times is reliable. Numbers can be missing or wrong, texts can have empty lines, and some files even have one after
 * every line.
 */
public final class SrtParser {

    /** The resolution that all tags in SubRip files are made for. It comes from the programs that turned these files into scripts first. */
    private static final int SCRIPT_WIDTH = 384;
    private static final int SCRIPT_HEIGHT = 288;
    private static final int BOTTOM_CENTER = 2;
    /** The direction of every line depends on its first letter. */
    private static final int AUTOMATIC_DIRECTION = -1;

    private final AssStyle style;

    public SrtParser(@NotNull SubtitleStyle style) {
        double scale = (double) SCRIPT_HEIGHT / SubtitleStyle.HEIGHT;
        int color = toScriptColor(style.color());
        int margin = (int) Math.round(style.margin() * scale);
        this.style = new AssStyle("Default", style.font(), style.size() * scale, color, color, toScriptColor(style.borderColor()), toScriptColor(style.shadowColor()), style.bold() ? 700 : 400, false, false, false, 1.0, 1.0, 0.0, 0.0, 1, style.border() * scale, style.shadow() * scale, BOTTOM_CENTER, margin, margin, margin, AUTOMATIC_DIRECTION);
    }

    /**
     * Scripts have red in the lowest byte, and the alpha is the other way around.
     */
    private static int toScriptColor(int color) {
        return (Integer.reverseBytes(color) >>> 8) | ((255 - (color >>> 24)) << 24);
    }

    /**
     * Reads a complete file.
     *
     * @param data The file in any encoding.
     */
    @NotNull
    public AssScript parse(byte @NotNull [] data) {
        AssScript script = this.createScript();
        byte[] text = TextDecoder.toUtf8(data);
        TimeLine times = new TimeLine(text);
        // The subtitle that the current line belongs to. Its text starts at -1 if there is none.
        int textStart = -1;
        long startTime = 0L;
        long endTime = 0L;
        String prefix = "";
        // Where the text ends if the next line has times, because the number in front of them isn't a part of it
        int textEnd = 0;
        boolean afterEmptyLine = false;
        // If the last line that isn't empty is a number with an empty line in front of it. It stays the number of the next subtitle then, no matter how many empty lines follow.
        boolean separateNumber = false;
        for (int lineStart = TextDecoder.getByteOrderMarkSize(text); lineStart < text.length; ) {
            int lineEnd = findLineEnd(text, lineStart);
            int next = ((lineEnd + 1) < text.length && (text[lineEnd] == '\r') && (text[lineEnd + 1] == '\n')) ? (lineEnd + 2) : (lineEnd + 1);
            if (times.read(lineStart, lineEnd)) {
                if (textStart >= 0) this.add(script, text, textStart, textEnd, prefix, startTime, endTime - startTime);
                startTime = times.getStartTime();
                endTime = times.getEndTime();
                prefix = times.readPosition(SCRIPT_WIDTH, SCRIPT_HEIGHT);
                textStart = Math.min(next, text.length);
                textEnd = next;
                afterEmptyLine = false;
                separateNumber = false;
            } else if (isEmpty(text, lineStart, lineEnd)) {
                if (!separateNumber) textEnd = next;
                afterEmptyLine = true;
            } else {
                boolean number = isNumber(text, lineStart, lineEnd);
                textEnd = number ? lineStart : next;
                separateNumber = number && afterEmptyLine;
                afterEmptyLine = false;
            }
            lineStart = next;
        }
        if (textStart >= 0) this.add(script, text, textStart, text.length, prefix, startTime, endTime - startTime);
        script.trim();
        return script;
    }

    private static int findLineEnd(byte[] text, int position) {
        while ((position < text.length) && (text[position] != '\n') && (text[position] != '\r')) position++;
        return position;
    }

    private static boolean isEmpty(byte[] text, int start, int end) {
        for (int i = start; i < end; i++) {
            if ((text[i] != ' ') && (text[i] != '\t')) return false;
        }
        return true;
    }

    /**
     * @param start Start of a line that isn't empty.
     */
    private static boolean isNumber(byte[] text, int start, int end) {
        for (int i = start; i < end; i++) {
            if (((text[i] < '0') || (text[i] > '9')) && (text[i] != ' ') && (text[i] != '\t')) return false;
        }
        return true;
    }

    /**
     * Makes a script without any events for a subtitle track of a video file. They follow with {@link #addPacket(AssScript, byte[], int, int, long, long)}.
     */
    @NotNull
    public AssScript createScript() {
        return new AssScript(this.style, SCRIPT_WIDTH, SCRIPT_HEIGHT);
    }

    /**
     * Adds a packet of a video file, which only contains the text of one subtitle. Does nothing if the same one exists already.
     *
     * @param script Made by {@link #createScript()}.
     * @param time When the subtitle starts, in milliseconds.
     * @param duration In milliseconds. 0 if it's unknown, then the subtitle ends when the next one starts.
     */
    public void addPacket(@NotNull AssScript script, byte @NotNull [] data, int offset, int size, long time, long duration) {
        this.add(script, data, offset, offset + size, "", time, duration);
    }

    private void add(AssScript script, byte[] data, int start, int end, String prefix, long time, long duration) {
        byte[] text = MarkupConverter.convert(data, start, end, prefix, this.style.fontSize());
        if (text.length > 0) script.addText(text, time, duration);
    }

}
