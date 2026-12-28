package de.keksuccino.persephone.markdown;

import de.keksuccino.persephone.markdown.MarkdownTableContext.Cell;
import de.keksuccino.persephone.markdown.MarkdownTableContext.Row;
import de.keksuccino.persephone.markdown.style.MarkdownStyle;
import de.keksuccino.persephone.markdown.style.MarkdownStyleOption;
import de.keksuccino.persephone.markdown.style.MarkdownTableGrid;
import de.keksuccino.persephone.rendering.GuiFills;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Measures and draws tables: their backgrounds, their lines, and the text of their cells.<br><br>
 *
 * The {@link MarkdownTableGrid} of the style decides how a table is built. With a full grid, the lines lie on the edges of the cells,
 * so the table is as big as its cells and the lines cover a part of their paddings. With a frame, the frame and the line below
 * the header take their own space, and the cells start behind them.
 */
final class MarkdownTablePainter {

    private MarkdownTablePainter() {
    }

    /**
     * Measures the columns, rows and cells of the table.
     */
    static void measure(@NotNull MarkdownRenderer renderer, @NotNull MarkdownTableContext table) {
        MarkdownStyle style = renderer.style;
        MarkdownScaling scaling = renderer.scaling;
        float paddingHorizontal = scaling.sized(style.tableCellPaddingLeft.get()) + scaling.sized(style.tableCellPaddingRight.get());
        float paddingVertical = scaling.sized(style.tableCellPaddingTop.get()) + scaling.sized(style.tableCellPaddingBottom.get());
        int columnCount = table.rows.isEmpty() ? 0 : table.rows.getFirst().cells.size();
        if (table.columnWidths.length != columnCount) {
            table.columnWidths = new float[columnCount];
        } else {
            Arrays.fill(table.columnWidths, 0.0F);
        }
        table.totalWidth = 0;
        table.totalRowHeight = 0;
        for (Row row : table.rows) {
            float textHeight = 0;
            for (int i = 0; i < row.cells.size(); i++) {
                Cell cell = row.cells.get(i);
                float textWidth = 0;
                for (MarkdownTextFragment fragment : cell.fragments) {
                    if (fragment.image != null) MarkdownImagePainter.measureInCell(renderer, fragment.image);
                    // The paddings of inline code are part of the width of its fragments, like in a line of text
                    textWidth += fragment.getRenderWidth();
                    boolean image = (fragment.image != null) && fragment.image.isLoaded();
                    textHeight = Math.max(textHeight, image ? fragment.getRenderHeight() : fragment.getTextHeight());
                }
                cell.textWidth = textWidth;
                table.columnWidths[i] = Math.max(table.columnWidths[i], getVisibleTextWidth(renderer, cell) + paddingHorizontal);
            }
            row.height = textHeight + paddingVertical;
            table.totalRowHeight += row.height;
        }
        for (float width : table.columnWidths) table.totalWidth += width;
        boolean frame = (style.tableGrid.get() == MarkdownTableGrid.FRAME);
        if (frame) table.totalWidth += getLineThickness(renderer) * 2;
        // The rows of a framed table start behind its frame, and the line below its header pushes the other rows down
        float rowOffsetY = frame ? getLineThickness(renderer) : 0.0F;
        for (int rowIndex = 0; rowIndex < table.rows.size(); rowIndex++) {
            Row row = table.rows.get(rowIndex);
            row.offsetY = rowOffsetY;
            rowOffsetY += row.height;
            if (rowIndex == 0) rowOffsetY += getHeaderSeparatorSpace(renderer, table);
        }
    }

    /**
     * Gives the fragments in the cells of the table their positions, for where the table is right now.
     */
    static void positionCells(@NotNull MarkdownTextFragment tableFragment, @NotNull MarkdownTableContext table) {
        MarkdownRenderer renderer = tableFragment.renderer;
        MarkdownStyle style = renderer.style;
        MarkdownScaling scaling = renderer.scaling;
        float paddingLeft = scaling.sized(style.tableCellPaddingLeft.get());
        float paddingRight = scaling.sized(style.tableCellPaddingRight.get());
        float paddingTop = scaling.sized(style.tableCellPaddingTop.get());
        float cellsX = getCellsX(renderer, tableFragment);
        for (Row row : table.rows) {
            float textY = tableFragment.y + row.offsetY + paddingTop;
            float cellX = cellsX;
            for (int cellIndex = 0; cellIndex < row.cells.size(); cellIndex++) {
                Cell cell = row.cells.get(cellIndex);
                float cellWidth = table.columnWidths[cellIndex];
                float freeWidth = cellWidth - paddingLeft - paddingRight - getVisibleTextWidth(renderer, cell);
                float alignmentOffset = 0;
                if (cell.alignment == MarkdownAlignment.CENTERED) {
                    alignmentOffset = freeWidth / 2;
                } else if (cell.alignment == MarkdownAlignment.RIGHT) {
                    alignmentOffset = freeWidth;
                }
                float fragmentX = scaling.snapX(cellX + paddingLeft + scaling.snapOffset(alignmentOffset));
                for (MarkdownTextFragment fragment : cell.fragments) {
                    fragment.x = fragmentX;
                    fragment.y = textY;
                    fragmentX += fragment.getRenderWidth();
                }
                cellX += cellWidth;
            }
        }
    }

    /**
     * Returns where the cells of the table start, which is behind the frame of a framed table.
     */
    private static float getCellsX(@NotNull MarkdownRenderer renderer, @NotNull MarkdownTextFragment tableFragment) {
        return (renderer.style.tableGrid.get() == MarkdownTableGrid.FRAME) ? (tableFragment.x + getLineThickness(renderer)) : tableFragment.x;
    }

    /**
     * Returns the height of the table.
     */
    static float getHeight(@NotNull MarkdownRenderer renderer, @NotNull MarkdownTableContext table) {
        float lineThickness = getLineThickness(renderer);
        if (renderer.style.tableGrid.get() == MarkdownTableGrid.FRAME) {
            return table.totalRowHeight + (lineThickness * 2) + getHeaderSeparatorSpace(renderer, table);
        }
        // The lines of a full grid lie on the cells, but the table keeps the room of one line per row and one more
        return table.totalRowHeight + (lineThickness * (table.rows.size() + 1));
    }

    /**
     * Returns the width of the text of a cell that columns get fitted to and that gets aligned inside of them.
     */
    private static float getVisibleTextWidth(@NotNull MarkdownRenderer renderer, @NotNull Cell cell) {
        if (!renderer.style.trimGlyphSpacing.get() || cell.fragments.isEmpty()) return cell.textWidth;
        MarkdownTextFragment last = cell.fragments.getLast();
        return Math.max(0.0F, cell.textWidth - (renderer.textFont.metrics().glyphSpacing() * last.getScale()));
    }

    private static float getLineThickness(@NotNull MarkdownRenderer renderer) {
        return renderer.scaling.sized(renderer.style.tableLineThickness.get());
    }

    /**
     * Returns the space the line below the header takes between the header and the first row, which is none if the line lies on the cells.
     */
    private static float getHeaderSeparatorSpace(@NotNull MarkdownRenderer renderer, @NotNull MarkdownTableContext table) {
        if ((renderer.style.tableGrid.get() != MarkdownTableGrid.FRAME) || !isHeaderRow(renderer, table, 0)) return 0.0F;
        return renderer.scaling.sized(renderer.style.tableHeaderSeparatorThickness.get());
    }

    /**
     * Returns if the row at the given index gets shown as the header of the table.
     */
    static boolean isHeaderRow(@NotNull MarkdownRenderer renderer, @NotNull MarkdownTableContext table, int rowIndex) {
        return renderer.style.tableShowHeader.get() && (rowIndex < table.rows.size()) && table.rows.get(rowIndex).header;
    }

    /**
     * Returns the background color of the row at the given index.<br>
     * The header row only looks like a header while the style shows table headers. Otherwise it is a row like every other
     * one, so the colors alternate from the first row of the table and not from the first row behind the header.
     */
    @NotNull
    static MarkdownStyleOption.ColorOption getRowBackgroundColor(@NotNull MarkdownRenderer renderer, @NotNull MarkdownTableContext table, int rowIndex) {
        if (isHeaderRow(renderer, table, rowIndex)) return renderer.style.tableHeaderBackgroundColor;
        int alternatingIndex = isHeaderRow(renderer, table, 0) ? (rowIndex - 1) : rowIndex;
        return (renderer.style.tableAlternateRows.get() && ((alternatingIndex % 2) == 1)) ? renderer.style.tableAlternateRowBackgroundColor : renderer.style.tableRowBackgroundColor;
    }

    /**
     * Draws the table. Its cells need to have their current positions.
     */
    static void render(@NotNull GuiGraphicsExtractor graphics, @NotNull MarkdownTextFragment tableFragment, @NotNull MarkdownTableContext table) {
        MarkdownRenderer renderer = tableFragment.renderer;
        MarkdownStyle style = renderer.style;
        boolean frame = (style.tableGrid.get() == MarkdownTableGrid.FRAME);
        float lineThickness = getLineThickness(renderer);
        float radius = MarkdownPaint.cornerRadius(renderer, style.tableCornerRadius.get());
        // The rows of a framed table follow the inside of its round corners
        float rowRadius = frame ? Math.max(0.0F, radius - lineThickness) : 0.0F;
        float tableX = tableFragment.x;
        float tableY = tableFragment.y;
        float tableWidth = table.totalWidth;
        float tableHeight = getHeight(renderer, table);
        float cellsX = getCellsX(renderer, tableFragment);
        float cellsWidth = frame ? (tableWidth - (lineThickness * 2)) : tableWidth;
        float headerSeparatorSpace = getHeaderSeparatorSpace(renderer, table);

        MarkdownPaint.box(graphics, renderer, tableX, tableY, tableX + tableWidth, tableY + tableHeight, radius, renderer.getRenderColor(style.tableBackgroundColor));

        float rowsEndY = tableY;
        for (int rowIndex = 0; rowIndex < table.rows.size(); rowIndex++) {
            Row row = table.rows.get(rowIndex);
            float rowY = tableY + row.offsetY;
            rowsEndY = rowY + row.height;
            if (!isVisible(renderer, rowY, rowsEndY + headerSeparatorSpace)) continue;
            int background = renderer.getRenderColor(getRowBackgroundColor(renderer, table, rowIndex));
            MarkdownPaint.box(graphics, renderer, cellsX, rowY, cellsX + cellsWidth, rowsEndY, (rowIndex == 0) ? rowRadius : 0.0F, (rowIndex == (table.rows.size() - 1)) ? rowRadius : 0.0F, background);
            if ((rowIndex == 0) && (headerSeparatorSpace > 0.0F)) {
                GuiFills.fill(graphics, cellsX, rowsEndY, cellsX + cellsWidth, rowsEndY + headerSeparatorSpace, renderer.getRenderColor(style.tableHeaderSeparatorColor));
            }
            for (Cell cell : row.cells) renderCell(graphics, cell);
        }

        int lineColor = renderer.getRenderColor(style.tableLineColor);
        if (frame) {
            MarkdownPaint.frame(graphics, renderer, tableX, tableY, tableX + tableWidth, tableY + tableHeight, lineThickness, radius, lineColor, lineColor);
        } else {
            renderGrid(graphics, renderer, table, tableX, tableY, rowsEndY, lineThickness, lineColor);
        }
    }

    /**
     * A table is a single line of the text, but it can be much taller than what is visible of it.
     */
    private static boolean isVisible(@NotNull MarkdownRenderer renderer, float top, float bottom) {
        return (top <= renderer.visibleBottom) && (bottom >= renderer.visibleTop);
    }

    private static void renderCell(@NotNull GuiGraphicsExtractor graphics, @NotNull Cell cell) {
        // Nothing keeps the text of a cell apart from the background of the code behind it, so all backgrounds come first
        for (int i = 0; i < cell.fragments.size(); i++) MarkdownCodePainter.renderInline(graphics, cell.fragments, i);
        for (MarkdownTextFragment fragment : cell.fragments) fragment.render(graphics);
    }

    /**
     * Draws the lines of a full grid onto the cells of the table.
     */
    private static void renderGrid(@NotNull GuiGraphicsExtractor graphics, @NotNull MarkdownRenderer renderer, @NotNull MarkdownTableContext table, float tableX, float tableY, float rowsEndY, float lineThickness, int lineColor) {
        float y = tableY;
        for (int i = 0; i <= table.rows.size(); i++) {
            if (isVisible(renderer, y, y + lineThickness)) GuiFills.fill(graphics, tableX, y, tableX + table.totalWidth, y + lineThickness, lineColor);
            if (i < table.rows.size()) y += table.rows.get(i).height;
        }
        if (isHeaderRow(renderer, table, 0)) {
            float headerY = tableY + table.rows.getFirst().height;
            GuiFills.fill(graphics, tableX, headerY, tableX + table.totalWidth, headerY + renderer.scaling.sized(renderer.style.tableHeaderSeparatorThickness.get()), renderer.getRenderColor(renderer.style.tableHeaderSeparatorColor));
        }
        float x = tableX;
        for (int i = 0; i <= table.columnWidths.length; i++) {
            GuiFills.fill(graphics, x, tableY, x + lineThickness, rowsEndY + lineThickness, lineColor);
            if (i < table.columnWidths.length) x += table.columnWidths[i];
        }
    }

}
