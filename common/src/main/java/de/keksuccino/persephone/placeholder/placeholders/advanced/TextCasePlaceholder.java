package de.keksuccino.persephone.placeholder.placeholders.advanced;

import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderAvailability;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.SharedParameters;
import de.keksuccino.persephone.registry.Category;
import de.keksuccino.persephone.text.TextCase;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Converts a text to another case. Formatting codes keep working, also the ones with {@code &}.
 */
public final class TextCasePlaceholder extends BuiltInPlaceholder {

    /** The line break of texts that have to fit in one line. */
    private static final String LINE_BREAK = "%n%";
    /** Stands for {@link #LINE_BREAK} while the text gets converted, because it would become {@code %N%} otherwise. Counts as whitespace, so it ends words and sentences, but never shows up in normal text. */
    private static final String LINE_BREAK_REPLACEMENT = "\u001E";

    private final TextCase textCase;

    public TextCasePlaceholder(@NotNull String id, @NotNull TextCase textCase, @NotNull String defaultText) {
        super(id, Category.ADVANCED, PlaceholderAvailability.EVERYWHERE, SharedParameters.text(defaultText));
        this.textCase = textCase;
    }

    @Override
    @Nullable
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        String text = dps.getValue("text");
        if (text == null) return null;
        // Names in code have no line breaks
        boolean hasLineBreaks = (this.textCase != TextCase.SNAKE) && (this.textCase != TextCase.KEBAB) && text.contains(LINE_BREAK);
        if (!hasLineBreaks) return this.textCase.convert(text, true);
        return this.textCase.convert(text.replace(LINE_BREAK, LINE_BREAK_REPLACEMENT), true).replace(LINE_BREAK_REPLACEMENT, LINE_BREAK);
    }

}
