package de.keksuccino.persephone.placeholder.placeholders.other;

import de.keksuccino.persephone.file.FileUtils;
import de.keksuccino.persephone.file.type.MediaKind;
import de.keksuccino.persephone.math.RandomUtils;
import de.keksuccino.persephone.parameter.NumberUnit;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.placeholder.BoundedConcurrentCache;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderAvailability;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.PlaceholderFileCache;
import de.keksuccino.persephone.placeholder.placeholders.PlaceholderFiles;
import de.keksuccino.persephone.registry.Category;
import de.keksuccino.persephone.web.WebCache;
import de.keksuccino.persephone.web.WebContent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;

/**
 * Picks a random line and keeps it for some time. The lines come from a {@code .txt} file, a link, or the text itself, which has {@code \n} between its lines then.
 *
 * <p>All placeholders with the same source show the same line.</p>
 */
public final class RandomTextPlaceholder extends BuiltInPlaceholder {

    private static final Parameter SOURCE = Parameter.builder("source", ParameterType.FILE_OR_URL).legacyNames("path").mediaKind(MediaKind.TEXT).defaultValue("Hello!\\nWelcome back!").example("/config/tips.txt").build();
    private static final Parameter INTERVAL = Parameter.builder("interval", ParameterType.INTEGER).min(0).unit(NumberUnit.SECONDS).defaultValue("10").optional().build();
    private static final String FILE_ENDING = ".txt";
    private static final String ESCAPED_LINE_BREAK = "\\n";
    private static final Duration WEB_REFRESH_INTERVAL = Duration.ofSeconds(30L);

    private final LongSupplier clockNanos;
    private final PlaceholderFileCache<List<String>> files;
    private final WebCache<List<String>> webFiles = WebCache.builder(WebContent::lines).refreshAfter(WEB_REFRESH_INTERVAL).build();
    /** Has a lot of space, because removing a source that is still in use changes its line too early. */
    private final BoundedConcurrentCache<String, Source> sources = new BoundedConcurrentCache<>(4096, 4_194_304L, (text, source) -> 128L + (text.length() * 2L));

    public RandomTextPlaceholder() {
        this(PlaceholderFiles::resolve, System::nanoTime);
    }

    RandomTextPlaceholder(@NotNull PlaceholderFileCache.PathResolver pathResolver, @NotNull LongSupplier clockNanos) {
        super("random_text", Category.OTHER, PlaceholderAvailability.EVERYWHERE, SOURCE, INTERVAL);
        this.withLegacyIdentifiers("randomtext");
        this.clockNanos = clockNanos;
        this.files = new PlaceholderFileCache<>("Persephone-RandomTextPlaceholder", pathResolver, FileUtils::readLines, List.of());
    }

    @Override
    @Nullable
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        String text = dps.getValue(SOURCE);
        if (text == null) return null;
        Source source = this.getSource(text);
        List<String> lines = source.directLines;
        // NULL until the file got loaded
        if (lines == null) lines = isLink(text) ? this.webFiles.get(text) : this.files.get(text.trim());
        if ((lines == null) || lines.isEmpty()) return "";
        return source.pickLine(lines, dps.getLong(INTERVAL), this.clockNanos.getAsLong());
    }

    /**
     * Forgets all files and picked lines.
     */
    public void clearLoadedContent() {
        this.files.clear();
        this.webFiles.clear();
        this.sources.clear();
    }

    @NotNull
    private Source getSource(@NotNull String text) {
        Source source = this.sources.get(text);
        if (source != null) return source;
        Source newSource = new Source(isDirectText(text) ? splitDirectText(text) : null);
        Source existing = this.sources.putIfAbsent(text, newSource);
        return (existing != null) ? existing : newSource;
    }

    /**
     * Only accepts lower case, because everything else is normal text here.
     */
    private static boolean isLink(@NotNull String text) {
        return text.startsWith("http://") || text.startsWith("https://");
    }

    private static boolean isDirectText(@NotNull String text) {
        return !isLink(text) && (text.contains(ESCAPED_LINE_BREAK) || !text.trim().toLowerCase(Locale.ROOT).endsWith(FILE_ENDING));
    }

    @NotNull
    private static List<String> splitDirectText(@NotNull String text) {
        // Leaves out empty lines at the end
        String[] lines = text.split(Pattern.quote(ESCAPED_LINE_BREAK));
        return (lines.length > 0) ? List.of(lines) : List.of(text);
    }

    private static final class Source {

        /** NULL if the lines come from a file or link. */
        @Nullable
        private final List<String> directLines;
        @Nullable
        private String pickedLine;
        private long pickedAtNanos;

        private Source(@Nullable List<String> directLines) {
            this.directLines = directLines;
        }

        /**
         * @param intervalSeconds How long to keep a line. It never changes if this isn't positive.
         */
        @NotNull
        private synchronized String pickLine(@NotNull List<String> lines, long intervalSeconds, long nowNanos) {
            if ((this.pickedLine == null) || ((intervalSeconds > 0L) && ((nowNanos - this.pickedAtNanos) >= TimeUnit.SECONDS.toNanos(intervalSeconds)))) {
                this.pickedLine = RandomUtils.pick(lines);
                this.pickedAtNanos = nowNanos;
            }
            return this.pickedLine;
        }

    }

}
