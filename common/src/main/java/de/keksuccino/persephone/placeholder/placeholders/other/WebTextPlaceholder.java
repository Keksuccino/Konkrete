package de.keksuccino.persephone.placeholder.placeholders.other;

import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderCategory;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import de.keksuccino.persephone.text.FormattingCodes;
import de.keksuccino.persephone.web.WebCache;
import de.keksuccino.persephone.web.WebContent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;

/**
 * The first line of a text file from the web, which only gets loaded once, until {@link #clearLoadedContent()}.
 */
public final class WebTextPlaceholder extends BuiltInPlaceholder {

    private static final String LINK = "link";

    private final WebCache<List<String>> webFiles = WebCache.builder(WebContent::lines).build();

    public WebTextPlaceholder() {
        super("webtext", PlaceholderCategory.OTHER, LINK, "http://somewebsite.com/textfile.txt");
    }

    @Override
    @Nullable
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        String value = dps.getValue(LINK);
        if (value == null) return null;
        String link = FormattingCodes.toAmpersands(value);
        if (!isWebSource(link)) return this.fail(dps, "This isn't a link to a website");
        List<String> lines = this.webFiles.get(link);
        if (lines != null) return lines.isEmpty() ? null : lines.getFirst();
        // The failure stays until loading works, so the text doesn't change every time the cache tries it again
        return (this.webFiles.getFailure(link) != null) ? null : "";
    }

    /**
     * Forgets all files, so they get loaded again.
     */
    public void clearLoadedContent() {
        this.webFiles.clear();
    }

}
