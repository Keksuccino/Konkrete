package de.keksuccino.persephone.markdown;

import org.jetbrains.annotations.NotNull;
import java.util.List;

/**
 * Finds the lists of a text.
 */
final class MarkdownLists {

    private MarkdownLists() {
    }

    /**
     * Tells the fragments of every list item if its list has an item that starts with "+". Has to run after every parse.<br>
     * A list with such an item reads like patch notes, which changes the markers of its "-" items.<br><br>
     *
     * A list is a run of lines that start a list item of any level, with nothing between them but blank lines.
     * Everything else ends it, and so does a line that belongs to another quote than the lines before it.
     */
    static void markListsWithPlusItems(@NotNull List<MarkdownTextFragment> fragments) {
        int listStart = -1;
        boolean listHasPlusItems = false;
        MarkdownQuoteContext listQuote = null;
        int lineStart = 0;
        int size = fragments.size();
        for (int index = 0; index < size; index++) {
            // A line of the text ends with the fragment that has the line break behind it
            if (!fragments.get(index).naturalLineBreakAfter && (index < (size - 1))) continue;
            MarkdownTextFragment item = null;
            boolean blank = true;
            for (int i = lineStart; i <= index; i++) {
                MarkdownTextFragment fragment = fragments.get(i);
                if (fragment.listLevel > 0) {
                    if ((item == null) || fragment.listItemStart) item = fragment;
                } else if (!isBlank(fragment)) {
                    blank = false;
                }
            }
            if (item != null) {
                if ((listStart >= 0) && (item.quote != listQuote)) {
                    if (listHasPlusItems) markItems(fragments, listStart, lineStart);
                    listStart = -1;
                }
                if (listStart < 0) {
                    listStart = lineStart;
                    listHasPlusItems = false;
                    listQuote = item.quote;
                }
                if (item.listMarker == MarkdownListMarker.PLUS) listHasPlusItems = true;
            } else if ((listStart >= 0) && !blank) {
                if (listHasPlusItems) markItems(fragments, listStart, lineStart);
                listStart = -1;
            }
            lineStart = index + 1;
        }
        if ((listStart >= 0) && listHasPlusItems) markItems(fragments, listStart, size);
    }

    /**
     * Returns if the fragment is nothing but empty space of a line, which is what a blank line is made of.
     */
    private static boolean isBlank(@NotNull MarkdownTextFragment fragment) {
        return fragment.text.isBlank() && (fragment.image == null) && !fragment.separationLine && !fragment.calloutMarker && (fragment.headlineLevel == 0) && (fragment.table == null) && (fragment.code == null);
    }

    private static void markItems(@NotNull List<MarkdownTextFragment> fragments, int start, int end) {
        for (int i = start; i < end; i++) {
            MarkdownTextFragment fragment = fragments.get(i);
            if (fragment.listLevel > 0) fragment.listHasPlusItems = true;
        }
    }

}
