package de.keksuccino.persephone.markdown;

import de.keksuccino.persephone.text.TextLines;
import de.keksuccino.persephone.text.Translations;
import net.minecraft.client.resources.language.I18n;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Where a {@link MarkdownRenderer} gets its text from, and the text it has to parse.
 */
final class MarkdownTextSource {

    private static final String NEWLINE_PERCENT = "%n%";
    private static final String NEWLINE_ESCAPED = "\\n";
    private static final String HTML_BREAK = "<br>";

    /** NULL if the text never changes on its own. */
    @Nullable
    private Supplier<String> supplier = null;
    /** The text as it got set or as the supplier returned it. */
    @NotNull
    private String text = "";
    @NotNull
    private String parsedText = "";
    private boolean removeHtmlBreaks = true;
    /** If the parsed text doesn't belong to the current text or settings anymore. */
    private boolean outdated = false;

    void setText(@NotNull String text) {
        this.supplier = null;
        this.takeText(Objects.requireNonNull(text));
    }

    void setSupplier(@NotNull Supplier<String> supplier) {
        this.supplier = Objects.requireNonNull(supplier);
        this.outdated = true;
    }

    void setTextWithPlaceholders(@NotNull String text) {
        // Setting the same text in every frame must not search its placeholders again
        if ((this.supplier instanceof MarkdownPlaceholderText current) && current.getOriginalText().equals(text)) return;
        this.setSupplier(new MarkdownPlaceholderText(text));
    }

    private void takeText(@NotNull String text) {
        if (text.equals(this.text)) return;
        this.text = text;
        this.outdated = true;
    }

    /**
     * @return The current text, before anything in it gets replaced for the parser.
     */
    @NotNull
    String getText() {
        if (this.supplier != null) this.takeText(this.supplier.get());
        return this.text;
    }

    boolean isRemovingHtmlBreaks() {
        return this.removeHtmlBreaks;
    }

    void setRemoveHtmlBreaks(boolean removeHtmlBreaks) {
        if (this.removeHtmlBreaks == removeHtmlBreaks) return;
        this.removeHtmlBreaks = removeHtmlBreaks;
        this.outdated = true;
    }

    /**
     * Returns if the parsed text is known to be outdated. A supplier can have a new text without this knowing it.
     */
    boolean isOutdated() {
        return this.outdated;
    }

    @NotNull
    String getParsedText() {
        return this.parsedText;
    }

    /**
     * Brings the parsed text up to date.
     *
     * @return If it changed.
     */
    boolean update() {
        String text = this.getText();
        if (!this.outdated) return false;
        this.outdated = false;
        String newText = (text.length() > MarkdownRenderer.MAX_TEXT_LENGTH) ? I18n.get("persephone.markdown.error.text_too_long", Translations.formatNumber(MarkdownRenderer.MAX_TEXT_LENGTH)) : this.prepareText(text);
        if (newText.equals(this.parsedText)) return false;
        this.parsedText = newText;
        return true;
    }

    /**
     * Turns everything that stands for a line break into a real one.
     */
    @NotNull
    private String prepareText(@NotNull String text) {
        text = TextLines.normalizeLineBreaks(text.replace(NEWLINE_PERCENT, "\n")).replace(NEWLINE_ESCAPED, "\n");
        return this.removeHtmlBreaks ? text.replace(HTML_BREAK, "") : text;
    }

}
