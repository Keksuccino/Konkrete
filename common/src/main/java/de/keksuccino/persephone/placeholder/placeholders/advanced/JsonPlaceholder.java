package de.keksuccino.persephone.placeholder.placeholders.advanced;

import de.keksuccino.persephone.file.FileUtils;
import de.keksuccino.persephone.file.type.MediaKind;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.placeholder.BoundedConcurrentCache;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderAvailability;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.PlaceholderFileCache;
import de.keksuccino.persephone.placeholder.placeholders.PlaceholderFiles;
import de.keksuccino.persephone.registry.Category;
import de.keksuccino.persephone.text.FormattingCodes;
import de.keksuccino.persephone.web.WebCache;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Reads a value from JSON, which can be the text itself, a file in the game directory, or something from the web. JSON from the web only gets loaded once, until {@link #clearLoadedContent()}.
 */
public final class JsonPlaceholder extends BuiltInPlaceholder {

    private static final Parameter SOURCE = Parameter.builder("source", ParameterType.FILE_OR_URL).mediaKind(MediaKind.TEXT).defaultValue("{\"greeting\":\"Hello\"}").example("https://example.com/news.json").build();
    private static final Parameter PATH = Parameter.builder("json_path", ParameterType.JSON_PATH).defaultValue("$.greeting").build();
    private static final JsonDocument MISSING_FILE = JsonDocument.parse("{}");

    private final BoundedConcurrentCache<String, JsonDocument> directDocuments = new BoundedConcurrentCache<>(256, 1_048_576L, (json, document) -> 512L + json.length());
    private final PlaceholderFileCache<JsonDocument> files;
    private final WebCache<JsonDocument> webDocuments;

    public JsonPlaceholder() {
        this(PlaceholderFiles::resolveInGameDirectory);
    }

    JsonPlaceholder(@NotNull PlaceholderFileCache.PathResolver pathResolver) {
        super("json", Category.ADVANCED, PlaceholderAvailability.EVERYWHERE, SOURCE, PATH);
        // The lines get joined without line breaks, so a text with a line break in it, which isn't allowed in JSON, still works
        this.files = new PlaceholderFileCache<>("Persephone-JsonPlaceholder", pathResolver, file -> JsonDocument.parse(String.join("", FileUtils.readLines(file))), MISSING_FILE);
        this.webDocuments = WebCache.builder(content -> JsonDocument.parse(content.text())).build();
    }

    @Override
    @Nullable
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        String source = dps.getValue(SOURCE);
        String path = dps.getValue(PATH);
        if ((source == null) || (path == null)) return null;
        source = FormattingCodes.toAmpersands(source);
        if (isDirectJson(source)) return this.getDirectDocument(source).read(path);
        if (isWebSource(source)) {
            JsonDocument document = this.webDocuments.get(source);
            if (document != null) return document.read(path);
            // The failure stays until loading works, so the text doesn't change every time the cache tries it again
            return (this.webDocuments.getFailure(source) != null) ? null : "";
        }
        JsonDocument document = this.files.getFresh(source);
        if (document == null) return "";
        return (document != MISSING_FILE) ? document.read(path) : this.fail(dps, "There is no such file, or placeholders can't read it");
    }

    /**
     * Forgets everything from files and the web, so it gets loaded again.
     */
    public void clearLoadedContent() {
        this.files.clear();
        this.webDocuments.clear();
    }

    @NotNull
    private JsonDocument getDirectDocument(@NotNull String json) {
        JsonDocument document = this.directDocuments.get(json);
        if (document == null) {
            document = JsonDocument.parse(json);
            this.directDocuments.put(json, document);
        }
        return document;
    }

    private static boolean isDirectJson(@NotNull String source) {
        String text = source.trim();
        return (text.startsWith("{") && text.endsWith("}")) || (text.startsWith("[") && text.endsWith("]"));
    }

}
