package de.keksuccino.persephone.placeholder.placeholders.advanced;

import de.keksuccino.persephone.file.FileUtils;
import de.keksuccino.persephone.file.type.MediaKind;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderAvailability;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.PlaceholderFileCache;
import de.keksuccino.persephone.placeholder.placeholders.PlaceholderFiles;
import de.keksuccino.persephone.registry.Category;
import de.keksuccino.persephone.web.WebCache;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.time.Duration;
import java.util.List;

/**
 * Shows the lines of a text file, or only the last ones, for example of a log. The file can be a local one or one from the web.
 */
public final class FileTextPlaceholder extends BuiltInPlaceholder {

    private static final String LAST_LINES_MODE = "last";
    /** The way people write a line break in the separator. No other escapes work there. */
    private static final String ESCAPED_LINE_BREAK = "\\n";
    private static final Parameter PATH_OR_URL = Parameter.builder("path_or_url", ParameterType.FILE_OR_URL).mediaKind(MediaKind.TEXT).defaultValue("/options.txt").example("https://example.com/news.txt").build();
    private static final Parameter MODE = Parameter.builder("mode", ParameterType.CHOICE).options("all", LAST_LINES_MODE).defaultValue("all").optional().build();
    private static final Parameter SEPARATOR = Parameter.builder("separator", ParameterType.TEXT).defaultValue(ESCAPED_LINE_BREAK).optional().build();
    private static final Parameter LAST_LINES = Parameter.builder("last_lines", ParameterType.INTEGER).min(1).defaultValue("1").optional().onlyWhen("mode", LAST_LINES_MODE).build();
    private static final Duration WEB_REFRESH_INTERVAL = Duration.ofSeconds(10L);

    private final PlaceholderFileCache<Lines> files;
    private final WebCache<Lines> webFiles = WebCache.builder(content -> new Lines(content.lines())).refreshAfter(WEB_REFRESH_INTERVAL).retryAfter(WEB_REFRESH_INTERVAL).build();

    public FileTextPlaceholder() {
        this(PlaceholderFiles::resolve);
    }

    FileTextPlaceholder(@NotNull PlaceholderFileCache.PathResolver pathResolver) {
        super("file_text", Category.FILES, PlaceholderAvailability.EVERYWHERE, PATH_OR_URL, MODE, SEPARATOR, LAST_LINES);
        this.files = new PlaceholderFileCache<>("Persephone-FileTextPlaceholder", pathResolver, file -> new Lines(FileUtils.readLines(file)), new Lines(List.of()));
    }

    @Override
    @NotNull
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        String source = dps.getValue(PATH_OR_URL);
        if ((source == null) || source.isEmpty()) return "";
        Lines lines = isWebSource(source) ? this.webFiles.get(source) : this.files.get(source);
        if (lines == null) return "";
        int count = dps.getChoice(MODE).equals(LAST_LINES_MODE) ? Math.max(1, dps.getInt(LAST_LINES)) : Integer.MAX_VALUE;
        return lines.join(dps.getString(SEPARATOR), count);
    }

    /**
     * Forgets all files, so they get read again.
     */
    public void clearLoadedContent() {
        this.files.clear();
        this.webFiles.clear();
    }

    private static final class Lines {

        private final List<String> lines;
        /** Nearly always, all placeholders for a file want the same text from it. */
        @Nullable
        private volatile JoinedLines lastJoined;

        private Lines(@NotNull List<String> lines) {
            this.lines = lines;
        }

        /**
         * @param count How many of the last lines to join.
         */
        @NotNull
        private String join(@NotNull String separator, int count) {
            JoinedLines joined = this.lastJoined;
            if ((joined == null) || (joined.count() != count) || !joined.separator().equals(separator)) {
                List<String> lastLines = this.lines.subList(Math.max(0, this.lines.size() - count), this.lines.size());
                joined = new JoinedLines(separator, count, String.join(separator.replace(ESCAPED_LINE_BREAK, "\n"), lastLines));
                this.lastJoined = joined;
            }
            return joined.text();
        }

    }

    private record JoinedLines(@NotNull String separator, int count, @NotNull String text) {
    }

}
