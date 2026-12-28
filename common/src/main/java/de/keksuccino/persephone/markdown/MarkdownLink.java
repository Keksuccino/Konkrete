package de.keksuccino.persephone.markdown;

import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;

/**
 * A link of the text, which gets hovered and clicked as a whole, no matter how many fragments it has.
 */
final class MarkdownLink {

    final Type type;
    /** The URL or the ID of the event. */
    final String target;
    final List<MarkdownTextFragment> fragments = new ArrayList<>();
    /** How many fragments of the link the mouse is over. {@link MarkdownTextFragment#setHovered(boolean)} keeps it up to date. */
    int hoveredFragments = 0;

    MarkdownLink(@NotNull Type type, @NotNull String target) {
        this.type = type;
        this.target = target;
    }

    boolean isHovered() {
        return this.hoveredFragments > 0;
    }

    enum Type {

        URL,
        CLICK_EVENT,
        HOVER_EVENT

    }

}
