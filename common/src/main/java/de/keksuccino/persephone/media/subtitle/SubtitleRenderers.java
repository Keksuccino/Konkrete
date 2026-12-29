package de.keksuccino.persephone.media.subtitle;

import de.keksuccino.persephone.media.subtitle.ass.AssRenderer;
import de.keksuccino.persephone.media.subtitle.ass.script.AssParser;
import de.keksuccino.persephone.media.subtitle.ass.script.AssScript;
import de.keksuccino.persephone.media.subtitle.ass.script.TextDecoder;
import de.keksuccino.persephone.media.subtitle.font.FontSource;
import de.keksuccino.persephone.media.subtitle.font.SubtitleFonts;
import de.keksuccino.persephone.media.subtitle.pgs.PgsRenderer;
import de.keksuccino.persephone.media.subtitle.srt.SrtParser;
import de.keksuccino.persephone.media.subtitle.srt.SrtRenderer;
import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import de.keksuccino.persephone.media.video.container.ByteSource;
import de.keksuccino.persephone.media.video.container.SubtitleTrackInfo;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Creates the {@link SubtitleRenderer} for every {@link SubtitleFormat}.
 */
public final class SubtitleRenderers {

    /** Way more than the text of any subtitles needs. */
    private static final int MAX_TEXT_SIZE = 256 * 1024 * 1024;
    /** How much of a text gets searched for something that tells its format. */
    private static final int MAX_SEARCHED = 256 * 1024;

    private SubtitleRenderers() {
    }

    /**
     * For a track inside of a video file, whose packets follow with {@link SubtitleRenderer#add(byte[], int, int, long, long)}.
     *
     * @param fonts The fonts that come with the video. They only get read when they are needed.
     */
    @NotNull
    public static SubtitleRenderer create(@NotNull SubtitleTrackInfo track, @NotNull List<FontSource> fonts, @NotNull SubtitleOptions options) {
        String language = track.track().language();
        return switch (track.format()) {
            case ASS -> createAss(AssParser.parseHeader(track.codecPrivate()), fonts, language, options);
            case SRT -> {
                SrtParser parser = new SrtParser(options.style());
                AssScript script = parser.createScript();
                yield new SrtRenderer(parser, script, createAss(script, fonts, language, options));
            }
            case PGS -> {
                PgsRenderer renderer = new PgsRenderer();
                renderer.setOnlyForced(options.onlyForced());
                yield renderer;
            }
        };
    }

    /**
     * For a complete file.
     *
     * @param file Gets closed by the renderer, or before this returns if it isn't needed anymore.
     * @throws VideoFormatException If it's no file with subtitles, or a format that isn't supported.
     */
    @NotNull
    public static SubtitleRenderer open(@NotNull ByteSource file, @NotNull SubtitleOptions options) throws IOException {
        try {
            byte[] start = read(file, 2);
            if ((start.length == 2) && (start[0] == 'P') && (start[1] == 'G')) {
                PgsRenderer renderer = PgsRenderer.open(file);
                renderer.setOnlyForced(options.onlyForced());
                return renderer;
            }
            byte[] text = TextDecoder.toUtf8(read(file, MAX_TEXT_SIZE));
            file.close();
            return createAss(parse(text, options), List.of(), EastAsianText.guessLanguage(text), options);
        } catch (Throwable ex) {
            file.close();
            throw ex;
        }
    }

    @NotNull
    private static AssRenderer createAss(@NotNull AssScript script, @NotNull List<FontSource> fonts, @Nullable String trackLanguage, @NotNull SubtitleOptions options) {
        SubtitleFonts allFonts = new SubtitleFonts(options.systemFonts());
        fonts.forEach(allFonts::add);
        allFonts.setLanguage((script.getLanguage() != null) ? script.getLanguage() : trackLanguage);
        return new AssRenderer(script, allFonts);
    }

    /**
     * Only looks at the text to find its format, because many files have the wrong name.
     *
     * @param text UTF-8.
     */
    @NotNull
    private static AssScript parse(byte @NotNull [] text, @NotNull SubtitleOptions options) throws VideoFormatException {
        int start = TextDecoder.getByteOrderMarkSize(text);
        // Everything that gets searched is ASCII, so it doesn't matter that this is wrong for all other characters
        String head = new String(text, start, Math.min(text.length - start, MAX_SEARCHED), StandardCharsets.ISO_8859_1).toLowerCase(Locale.ROOT);
        // Any text can mention these formats, so only the start of the file counts
        if (head.startsWith("webvtt")) throw new VideoFormatException(Problem.SUBTITLE_FORMAT, "WebVTT");
        if (head.startsWith("# vobsub index")) throw new VideoFormatException(Problem.SUBTITLE_FORMAT, "VobSub");
        boolean events = head.contains("[events]") && head.contains("dialogue:");
        if (events || head.contains("[script info]") || head.contains("[v4")) return AssParser.parse(text);
        if (!head.contains("->")) throw new VideoFormatException(Problem.BROKEN_DATA, "no subtitles");
        return new SrtParser(options.style()).parse(text);
    }

    /**
     * Reads from the start of the file, but not more than the given number of bytes.
     */
    private static byte @NotNull [] read(@NotNull ByteSource file, int maxSize) throws IOException {
        byte[] data = new byte[(int) Math.min(maxSize, Math.max(8192L, file.size() + 1L))];
        int size = 0;
        while (true) {
            if (size == data.length) {
                if (size == maxSize) return data;
                data = Arrays.copyOf(data, (int) Math.min(maxSize, data.length * 2L));
            }
            int count = file.read(size, data, size, data.length - size);
            if (count <= 0) return Arrays.copyOf(data, size);
            size += count;
        }
    }

}
