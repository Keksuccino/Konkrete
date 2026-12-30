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
import de.keksuccino.persephone.media.subtitle.tx3g.TimedTextConverter;
import de.keksuccino.persephone.media.subtitle.tx3g.TimedTextRenderer;
import de.keksuccino.persephone.media.subtitle.vtt.VttRenderer;
import de.keksuccino.persephone.media.subtitle.vtt.file.VttFile;
import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import de.keksuccino.persephone.media.video.container.ByteSource;
import de.keksuccino.persephone.media.video.container.SubtitleTrackInfo;
import de.keksuccino.persephone.util.CloseableUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Creates {@link SubtitleRenderer}s. Only needed to draw subtitles for something else than a {@link de.keksuccino.persephone.media.video.player.VideoPlayer}, which does all of this on its own.
 * <ul>
 *     <li>{@link #open(ByteSource, SubtitleOptions)} is for subtitles in their own file, for example an SRT or ASS file. All of them are in the renderer right away.</li>
 *     <li>{@link #create(SubtitleTrackInfo, List, SubtitleOptions)} is for a subtitle track inside of a video file. The renderer is empty until the packets of the track get added.</li>
 * </ul>
 */
public final class SubtitleRenderers {

    /** Way more than the text of any subtitles needs. */
    private static final int MAX_TEXT_SIZE = 256 * 1024 * 1024;
    /** How much of a text gets searched for something that tells its format. */
    private static final int MAX_SEARCHED = 256 * 1024;

    private SubtitleRenderers() {
    }

    /**
     * Makes a renderer for a subtitle track inside of a video file. <b>It's empty and shows nothing until the packets of the track get added:</b>
     *
     * <pre>{@code
     * demuxer.selectTracks(trackInfo.track());
     * for (Packet packet = demuxer.readPacket(); packet != null; packet = demuxer.readPacket()) {
     *     renderer.add(packet.data(), packet.offset(), packet.size(), packet.timestampNanos(), packet.durationNanos());
     * }
     * }</pre>
     *
     * Drawing can start before all of them are there. For subtitles in their own file, use {@link #open(ByteSource, SubtitleOptions)}.
     *
     * @param track One of {@link de.keksuccino.persephone.media.video.container.Demuxer#getSubtitleTracks()}.
     * @param fonts The fonts that come with the video, which are normally some of the {@link de.keksuccino.persephone.media.video.container.Demuxer#getAttachments()}. Can be empty, then other fonts
     * replace them. They only count for text that names them, and never replace the font in the options. PGS doesn't need any. They only get read when a text needs them, by the thread that draws, so whatever they read from has to stay open as long as the renderer is in use. If a font
     * can't get read, text can look wrong or be missing, and only a warning in the log tells it.
     * @param options A renderer keeps its options. Other ones need a new renderer.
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
            case WEBVTT -> createWebVtt(VttFile.createTrack(track.codecPrivate(), language), fonts, language, options);
            case TX3G -> {
                TimedTextConverter converter = new TimedTextConverter(track.codecPrivate(), options);
                yield new TimedTextRenderer(converter, createAss(converter.getScript(), fonts, language, options));
            }
        };
    }

    /**
     * Opens a subtitle file: SRT, ASS, SSA, WebVTT, or PGS (".sup"). Only its content decides about the format, not its name, and text can have any common encoding. For a subtitle track inside of a video
     * file, use {@link #create(SubtitleTrackInfo, List, SubtitleOptions)}.<br><br>
     *
     * This goes through the whole file before it returns, so don't call it on the render thread.
     *
     * @param file For example a {@link de.keksuccino.persephone.media.video.container.FileByteSource}. Always gets closed by this method or by the renderer, also after an exception. PGS files stay
     * open until the renderer gets closed, because their images only get read when they are needed.
     * @param options A renderer keeps its options. Other ones need a new renderer.
     * @throws VideoFormatException {@link Problem#SUBTITLE_FORMAT} for VobSub, which isn't supported, and {@link Problem#BROKEN_DATA} if the file doesn't look like subtitles at all.
     * @throws IOException If the file can't get read.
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
            String language = EastAsianText.guessLanguage(text);
            if (VttFile.isWebVtt(text)) return createWebVtt(VttFile.parse(text, null), List.of(), language, options);
            return createAss(parse(text, options), List.of(), language, options);
        } catch (Throwable ex) {
            CloseableUtils.closeAfterProblem(file, ex);
            throw ex;
        }
    }

    @NotNull
    private static AssRenderer createAss(@NotNull AssScript script, @NotNull List<FontSource> fonts, @Nullable String trackLanguage, @NotNull SubtitleOptions options) {
        return new AssRenderer(script, createFonts(fonts, (script.getLanguage() != null) ? script.getLanguage() : trackLanguage, options));
    }

    @NotNull
    private static VttRenderer createWebVtt(@NotNull VttFile file, @NotNull List<FontSource> fonts, @Nullable String language, @NotNull SubtitleOptions options) {
        return new VttRenderer(file, createFonts(fonts, language, options), options.webVttStyle());
    }

    @NotNull
    private static SubtitleFonts createFonts(@NotNull List<FontSource> fonts, @Nullable String language, @NotNull SubtitleOptions options) {
        SubtitleFonts allFonts = new SubtitleFonts(options.systemFonts());
        fonts.forEach(allFonts::add);
        allFonts.setLanguage(language);
        return allFonts;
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
        // Any text can mention this format, so only the start of the file counts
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
