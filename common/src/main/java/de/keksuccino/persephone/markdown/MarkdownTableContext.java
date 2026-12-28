package de.keksuccino.persephone.markdown;

import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;

/**
 * The content of a table and the sizes {@link MarkdownTablePainter} measured for it. The sizes only depend on things that need a new layout when they change, so the layout measures every table once,
 * and rendering, hit tests and size queries all use the measured sizes.
 */
final class MarkdownTableContext {

    /** The first one is the header. */
    final List<Row> rows = new ArrayList<>();
    float[] columnWidths = new float[0];
    float totalWidth = 0;
    /** The height of all rows together, without the lines of the table. */
    float totalRowHeight = 0;
    /** If one of the cells holds an image, so the sizes of the table change when it finishes loading. */
    boolean containsImages = false;

    static final class Row {

        final List<Cell> cells = new ArrayList<>();
        final boolean header;
        float height = 0;
        /** The distance from the top of the table to the top of the row. */
        float offsetY = 0;

        Row(boolean header) {
            this.header = header;
        }

    }

    static final class Cell {

        final List<MarkdownTextFragment> fragments;
        final MarkdownAlignment alignment;
        /** The width of all fragments of the cell together, with the paddings of the inline code in it. */
        float textWidth = 0;

        Cell(@NotNull List<MarkdownTextFragment> fragments, @NotNull MarkdownAlignment alignment) {
            this.fragments = fragments;
            this.alignment = alignment;
        }

    }

}
