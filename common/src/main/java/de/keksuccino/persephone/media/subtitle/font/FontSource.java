package de.keksuccino.persephone.media.subtitle.font;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.nio.file.Path;

/**
 * A font for subtitles that doesn't have to be installed on the computer, for example one that comes with a video. Give it to
 * {@link de.keksuccino.persephone.media.subtitle.SubtitleRenderers#create SubtitleRenderers.create}, and the ASS or SRT subtitles of this renderer can use it.
 *
 * <pre>{@code
 * List<FontSource> fonts = List.of(FontSource.of(directory.resolve("my_font.ttf")));
 * SubtitleRenderer renderer = SubtitleRenderers.create(track, fonts, SubtitleOptions.DEFAULT);
 * }</pre>
 *
 * Only text that asks for a name inside of the file gets the font. That's the name of its family (like "Arial"), or the one of the single font: the full name (like "Arial Bold") for fonts with TrueType
 * outlines, and the PostScript name (like "MyriadPro-Bold") for fonts with PostScript outlines. The name of the file doesn't matter. If the computer has a font with the same name, the one from the
 * source gets used.<br><br>
 *
 * TrueType and OpenType fonts work, collections with several fonts, WOFF and WOFF2. Variable fonts always have their default look. The content of the file decides what it is, not its extension.
 * Anything else gets ignored. A file that can't get read gets ignored too, with a warning in the log.<br><br>
 *
 * <b>The font has to stay readable until the renderer is closed.</b> The renderer starts reading when it draws the first text, and later it loads more glyphs whenever it needs them. If they can't get
 * read anymore, letters are missing. Nobody closes a source. If there is something behind it that has to be closed, like a video file, close it after the renderer.<br><br>
 *
 * {@link #of(Path)} is for files and {@link #of(String, byte[])} for fonts in the memory. Only implement this interface for fonts that are somewhere else, for example in the middle of a larger file.
 */
public interface FontSource {

    /**
     * Name of the file, only for messages in the log. Subtitles don't find the font by it, they use the names inside of the file.
     */
    @NotNull
    String getName();

    /**
     * The exact size of the file in bytes. With a wrong one, parts of the font are missing or can't get read.
     */
    long getSize() throws IOException;

    /**
     * Reads a part of the file. There are only a few calls, mostly for complete tables of the font or for blocks with several kilobytes, so this doesn't need a buffer.<br><br>
     *
     * A renderer always reads in the thread that uses it. If several renderers have the same source, they can call this at the same time.
     *
     * @param position The first byte, counted from the start of the file.
     * @return Exactly {@code length} bytes, never less. Nobody changes the array, so it can be one that the source keeps for itself.
     * @throws IOException If the file ends before the last one of these bytes, or if it can't get read. What the renderer wanted to read normally stays missing after that, which can be the complete
     * font. So don't throw this because of something that is over in a moment. The renderer doesn't catch any other exceptions.
     */
    byte @NotNull [] read(long position, int length) throws IOException;

    /**
     * A font file on the disk, inside of a mod, or in any other place that has a {@link Path}. Nothing has to be closed, because the file is only open while something gets read from it. It must not
     * be deleted or changed until the renderer is closed.<br><br>
     *
     * This doesn't check the file. If it doesn't exist, there is a warning in the log when the renderer needs it, and the subtitles use another font.
     */
    @NotNull
    static FontSource of(@NotNull Path file) {
        return new FileFontSource(file);
    }

    /**
     * A font in the memory. All formats work that also work as a file.
     *
     * @param name Only for messages in the log, for example the name of the file. Subtitles can't find the font by it, they use the names inside of the data.
     * @param data The complete file. The array doesn't get copied, and parts of it get read long after this call. So it must never change anymore, otherwise letters look broken.
     */
    @NotNull
    static FontSource of(@NotNull String name, byte @NotNull [] data) {
        return new MemoryFontSource(name, data);
    }

}
