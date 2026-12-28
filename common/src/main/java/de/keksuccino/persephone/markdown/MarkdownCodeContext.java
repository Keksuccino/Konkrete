package de.keksuccino.persephone.markdown;

import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;

/**
 * A code block or the code inside of a line, which all of its fragments share. The parser only gives it to fragments it adds, so there always is a first and a last one.
 */
final class MarkdownCodeContext {

    final List<MarkdownTextFragment> fragments = new ArrayList<>();
    /** If this is a code block with lines of its own. */
    final boolean block;

    MarkdownCodeContext(boolean block) {
        this.block = block;
    }

    @NotNull
    MarkdownTextFragment getStart() {
        return this.fragments.getFirst();
    }

    /**
     * Returns the last fragment of the code, which is the last piece of a fragment that got split over several lines.
     */
    @NotNull
    MarkdownTextFragment getEnd() {
        return this.fragments.getLast().getLastPiece();
    }

}
