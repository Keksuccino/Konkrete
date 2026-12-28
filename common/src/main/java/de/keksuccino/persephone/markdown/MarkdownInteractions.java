package de.keksuccino.persephone.markdown;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Knows what the mouse does with the text of a {@link MarkdownRenderer}: which link it is over, and which hover events fire when it enters them.
 */
final class MarkdownInteractions {

    private final MarkdownRenderer renderer;
    /** The hover events of the text, looked up once per parse, because walking all fragments in every frame is expensive. */
    private final List<MarkdownLink> hoverEvents = new ArrayList<>();
    /** The IDs of the hover events the mouse was over when {@link #updateHoverEvents()} ran last. */
    private final Set<String> hoveredEventIds = new HashSet<>();

    MarkdownInteractions(@NotNull MarkdownRenderer renderer) {
        this.renderer = renderer;
    }

    /**
     * Looks up the hover events of the text. Has to run after every parse.
     */
    void collect(@NotNull List<MarkdownTextFragment> fragments) {
        this.hoverEvents.clear();
        this.collectHoverEvents(fragments);
    }

    private void collectHoverEvents(@NotNull List<MarkdownTextFragment> fragments) {
        for (MarkdownTextFragment fragment : fragments) {
            MarkdownLink link = fragment.link;
            if ((link != null) && (link.type == MarkdownLink.Type.HOVER_EVENT) && (link.fragments.getFirst() == fragment)) this.hoverEvents.add(link);
            if (fragment.table == null) continue;
            for (MarkdownTableContext.Row row : fragment.table.rows) {
                for (MarkdownTableContext.Cell cell : row.cells) this.collectHoverEvents(cell.fragments);
            }
        }
    }

    /**
     * Updates if the mouse is over the given fragments, including the ones in the cells of tables. They need to have their current positions.
     *
     * @return If the mouse is over a link or an event.
     */
    boolean updateHovered(@NotNull List<MarkdownTextFragment> fragments, int mouseX, int mouseY) {
        boolean overLink = false;
        for (int i = 0; i < fragments.size(); i++) {
            MarkdownTextFragment fragment = fragments.get(i);
            fragment.setHovered(fragment.contains(mouseX, mouseY));
            if ((fragment.link != null) && fragment.isHovered()) overLink = true;
            if (fragment.table == null) continue;
            for (MarkdownTableContext.Row row : fragment.table.rows) {
                for (MarkdownTableContext.Cell cell : row.cells) {
                    if (this.updateHovered(cell.fragments, mouseX, mouseY)) overLink = true;
                }
            }
        }
        return overLink;
    }

    /**
     * Fires the hover event of every event the mouse entered since the last call.<br>
     * Events with the same ID count as one, so moving the mouse between them doesn't fire again.
     */
    void updateHoverEvents() {
        if (!this.hoveredEventIds.isEmpty()) this.hoveredEventIds.removeIf(id -> !this.isHovered(id));
        // The event runs code of others, which can make the renderer parse a new text, so the list can change while walking it
        for (int i = 0; i < this.hoverEvents.size(); i++) {
            MarkdownLink event = this.hoverEvents.get(i);
            if (event.isHovered() && this.hoveredEventIds.add(event.target)) this.renderer.eventHandler.onTextHovered(event.target);
        }
    }

    private boolean isHovered(@NotNull String eventId) {
        for (int i = 0; i < this.hoverEvents.size(); i++) {
            MarkdownLink event = this.hoverEvents.get(i);
            if (event.isHovered() && event.target.equals(eventId)) return true;
        }
        return false;
    }

    /**
     * Returns the link at the given position that reacts to clicks, or NULL if there is none.
     */
    @Nullable
    MarkdownLink getClickableLinkAt(double x, double y) {
        MarkdownLayout layout = this.renderer.layout;
        List<MarkdownTextLine> lines = this.renderer.lines;
        layout.updateVisibleLines();
        for (int i = layout.firstVisibleLine; (i < layout.visibleLinesEnd) && (i < lines.size()); i++) {
            MarkdownTextLine line = lines.get(i);
            if (!layout.isLineVisible(line)) continue;
            for (MarkdownTextFragment fragment : line.fragments) {
                if (!fragment.contains(x, y)) continue;
                MarkdownLink link = fragment.getLinkAt(x, y);
                return ((link != null) && (link.type != MarkdownLink.Type.HOVER_EVENT)) ? link : null;
            }
        }
        return null;
    }

    void click(@NotNull MarkdownLink link) {
        if (link.type == MarkdownLink.Type.URL) {
            this.renderer.eventHandler.onLinkClicked(link.target);
        } else {
            this.renderer.eventHandler.onTextClicked(link.target);
        }
    }

    /**
     * Makes all given fragments and all hover events forget that the mouse was over them.
     */
    void resetHovered(@NotNull List<MarkdownTextFragment> fragments) {
        this.resetHoveredFragments(fragments);
        this.hoveredEventIds.clear();
    }

    /**
     * Makes all given fragments forget that the mouse was over them, including the fragments in table cells.
     * Hover events notice that on their own the next time they get updated.
     */
    void resetHoveredFragments(@NotNull List<MarkdownTextFragment> fragments) {
        for (MarkdownTextFragment fragment : fragments) {
            fragment.setHovered(false);
            if (fragment.table == null) continue;
            for (MarkdownTableContext.Row row : fragment.table.rows) {
                for (MarkdownTableContext.Cell cell : row.cells) this.resetHoveredFragments(cell.fragments);
            }
        }
    }

}
