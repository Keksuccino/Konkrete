package de.keksuccino.persephone.placeholder;

import org.jetbrains.annotations.NotNull;
import java.util.List;

/**
 * What a text with placeholders would look like right now, see {@link PlaceholderParser#preview(String)}.
 *
 * <pre>{@code
 * PlaceholderPreview preview = PlaceholderParser.preview(text);
 * String shown = preview.isComplete() ? preview.text() : preview.unavailable().getFirst().getAvailability().getFirst().getDescription();
 * }</pre>
 *
 * @param text The text with all placeholders replaced that work right now. The others stand in it like in the original text.
 * @param unavailable The placeholders that don't work where the game is right now, in the order they have in the text and without duplicates. {@link Placeholder#getAvailability()} tells where they do.
 */
public record PlaceholderPreview(@NotNull String text, @NotNull List<Placeholder> unavailable) {

    public PlaceholderPreview {
        unavailable = List.copyOf(unavailable);
    }

    /**
     * If all placeholders work right now.
     */
    public boolean isComplete() {
        return this.unavailable.isEmpty();
    }

}
