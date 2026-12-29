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
 * @param text The text with all placeholders replaced that work right now. The others stand in it like in the original text, and so do placeholders that have one of the others in their parameters.
 * @param unavailable The placeholders that don't work where the game is right now, in the order they have in the text and without duplicates. {@link Placeholder#getAvailability()} tells where they
 *                    do. A placeholder that only stays in the text because of its parameters isn't in this list, only the one in its parameters. If both don't work, it's only the outer one.
 */
public record PlaceholderPreview(@NotNull String text, @NotNull List<Placeholder> unavailable) {

    public PlaceholderPreview {
        unavailable = List.copyOf(unavailable);
    }

    /**
     * If no placeholder had to stay in the text because it doesn't work right now. There can still be unknown or broken placeholders in the text, which {@link PlaceholderParser#findProblems(String)}
     * finds.
     */
    public boolean isComplete() {
        return this.unavailable.isEmpty();
    }

}
