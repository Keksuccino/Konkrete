package de.keksuccino.persephone.markdown;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * A quote or callout of the text, which all fragments of its lines share. The parser adds a fragment as soon as it opens one, so there always is a first and a last one.
 */
final class MarkdownQuoteContext {

    final List<MarkdownTextFragment> fragments = new ArrayList<>();
    /** NULL for normal quotes. */
    @Nullable
    final MarkdownCalloutType calloutType;

    MarkdownQuoteContext(@Nullable MarkdownCalloutType calloutType) {
        this.calloutType = calloutType;
    }

    @NotNull
    MarkdownTextFragment getStart() {
        return this.fragments.getFirst();
    }

    /**
     * Returns the last fragment of the quote, which is the last piece of a fragment that got split over several lines.
     */
    @NotNull
    MarkdownTextFragment getEnd() {
        return this.fragments.getLast().getLastPiece();
    }

}
