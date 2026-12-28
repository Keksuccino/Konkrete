package de.keksuccino.persephone.markdown;

import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static de.keksuccino.persephone.markdown.MarkdownSyntax.*;

/**
 * Finds the tables of a Markdown text and parses their rows and cells.
 */
final class MarkdownTableParser {

    /**
     * A table of the text.
     *
     * @param start The index of the first character of the first line of the table.
     * @param end The index behind the last line of the table, which is the line break that ends that line or the end of the text.
     */
    record Table(int start, int end, @NotNull MarkdownTableContext context) {
    }

    private MarkdownTableParser() {
    }

    /**
     * Finds all tables of the text and parses their cells. The tables come in the order of their lines.
     */
    @NotNull
    static List<Table> findTables(@NotNull String markdownText, @NotNull MarkdownExtensions extensions) {
        // Tables need pipes
        if (markdownText.indexOf(VERTICAL_BAR_CHAR) == -1) return Collections.emptyList();

        List<Table> tables = new ArrayList<>();
        String[] lines = markdownText.split(NEWLINE);
        // Index of the current line in the text
        int lineStart = 0;

        for (int i = 0; i < lines.length; i++) {
            String currentLine = lines[i];
            String nextLine = (i + 1 < lines.length) ? lines[i + 1] : null;

            if ((nextLine != null) && isTableRow(currentLine) && isTableSeparatorLine(nextLine)) {
                int tableStart = lineStart;
                MarkdownTableContext table = new MarkdownTableContext();
                List<MarkdownAlignment> alignments = parseTableAlignments(nextLine);
                MarkdownTableContext.Row header = parseRow(currentLine, true, alignments, Integer.MAX_VALUE, extensions);
                table.rows.add(header);

                // Skip the separator line
                lineStart += currentLine.length() + nextLine.length() + 2;
                i += 2;

                while ((i < lines.length) && isTableRow(lines[i])) {
                    table.rows.add(parseRow(lines[i], false, alignments, header.cells.size(), extensions));
                    lineStart += lines[i].length() + 1;
                    i++;
                }

                // Every line of the table was counted with a line break behind it, and the one behind its last line is no part of the table
                tables.add(new Table(tableStart, lineStart - 1, table));
                // The loop goes on with the line behind the table
                i--;
            } else {
                lineStart += currentLine.length() + 1;
            }
        }

        return tables;
    }

    /**
     * @param alignments The alignments of the columns of the table. Cells in columns behind the last one are on the left.
     * @param columns How many columns the table has. There is no place for more cells than that, so they get ignored.
     */
    @NotNull
    private static MarkdownTableContext.Row parseRow(@NotNull String line, boolean header, @NotNull List<MarkdownAlignment> alignments, int columns, @NotNull MarkdownExtensions extensions) {
        MarkdownTableContext.Row row = new MarkdownTableContext.Row(header);
        List<String> cells = splitRow(line);
        for (int column = 0; (column < cells.size()) && (column < columns); column++) {
            // A cell is a single line, so it can't hold a table itself
            List<MarkdownTextFragment> fragments = MarkdownFragmentParser.parseFragments(cells.get(column), true, Collections.emptyList(), extensions);
            if (header) {
                for (MarkdownTextFragment fragment : fragments) fragment.tableHeader = true;
            }
            row.cells.add(new MarkdownTableContext.Cell(fragments, (column < alignments.size()) ? alignments.get(column) : MarkdownAlignment.LEFT));
        }
        return row;
    }

    private static boolean isTableRow(@NotNull String line) {
        if (line.indexOf(VERTICAL_BAR_CHAR) == -1) return false;
        String structuralLine = splitLeadingFormattingTokens(line.trim()).content.trim();
        return containsCellSeparator(structuralLine) && !isTableSeparatorLine(line);
    }

    private static boolean isTableSeparatorLine(@NotNull String line) {
        if (line.indexOf(VERTICAL_BAR_CHAR) == -1) return false;
        String structuralLine = splitLeadingFormattingTokens(line.trim()).content.trim();
        return containsCellSeparator(structuralLine) && hasOnlyTableSeparatorCells(structuralLine);
    }

    /**
     * Returns if the line holds nothing but table separator cells, which are rows of dashes with an optional colon at each end.
     * The cells are split by pipes, with optional whitespace around the pipes and optional pipes at both ends of the line.
     *
     * <p>This reads the line in a loop on purpose. A regular expression goes one call deeper for every cell, which overflows
     * the stack for lines with thousands of cells.</p>
     */
    private static boolean hasOnlyTableSeparatorCells(@NotNull String line) {
        int length = line.length();
        int index = skipWhitespace(line, 0);
        if ((index < length) && (line.charAt(index) == VERTICAL_BAR_CHAR)) index = skipWhitespace(line, index + 1);
        while (true) {
            if ((index < length) && (line.charAt(index) == COLON_CHAR)) index++;
            int dashesStart = index;
            while ((index < length) && (line.charAt(index) == MINUS_CHAR)) index++;
            if (index == dashesStart) return false;
            if ((index < length) && (line.charAt(index) == COLON_CHAR)) index++;
            index = skipWhitespace(line, index);
            if (index == length) return true;
            if (line.charAt(index) != VERTICAL_BAR_CHAR) return false;
            index = skipWhitespace(line, index + 1);
            if (index == length) return true;
        }
    }

    /**
     * Returns the index of the first character at or after the given index that is no space, tab, line break, vertical tab, form feed or carriage return.
     */
    private static int skipWhitespace(@NotNull String text, int index) {
        while (index < text.length()) {
            char c = text.charAt(index);
            if ((c != SPACE_CHAR) && ((c < '\t') || (c > '\r'))) break;
            index++;
        }
        return index;
    }

    @NotNull
    private static List<String> splitRow(@NotNull String line) {
        LeadingFormattingTokens leadingFormatting = splitLeadingFormattingTokens(line.trim());
        String trimmed = leadingFormatting.content.trim();
        if (trimmed.startsWith(VERTICAL_BAR)) trimmed = trimmed.substring(1);
        // A pipe that is text of the last cell is not the pipe that closes the row
        if (!trimmed.isEmpty() && isCellSeparator(trimmed, trimmed.length() - 1)) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        List<String> cells = splitAtPipes(trimmed);
        if (!leadingFormatting.tokens.isEmpty()) cells.set(0, leadingFormatting.tokens + cells.getFirst());
        return cells;
    }

    @NotNull
    private static List<MarkdownAlignment> parseTableAlignments(@NotNull String separatorLine) {
        List<MarkdownAlignment> alignments = new ArrayList<>();
        String trimmed = splitLeadingFormattingTokens(separatorLine.trim()).content.trim();
        if (trimmed.startsWith(VERTICAL_BAR)) trimmed = trimmed.substring(1);
        if (trimmed.endsWith(VERTICAL_BAR)) trimmed = trimmed.substring(0, trimmed.length() - 1);
        for (String cell : splitAtPipes(trimmed)) {
            if (cell.startsWith(COLON) && cell.endsWith(COLON)) {
                alignments.add(MarkdownAlignment.CENTERED);
            } else if (cell.endsWith(COLON)) {
                alignments.add(MarkdownAlignment.RIGHT);
            } else {
                alignments.add(MarkdownAlignment.LEFT);
            }
        }
        return alignments;
    }

    @NotNull
    private static LeadingFormattingTokens splitLeadingFormattingTokens(@NotNull String line) {
        int index = 0;
        while (((index + 1) < line.length()) && isFormattingCode(line, index)) index += 2;
        return new LeadingFormattingTokens(line.substring(0, index), line.substring(index));
    }

    private record LeadingFormattingTokens(@NotNull String tokens, @NotNull String content) {
    }

    /**
     * Returns if the character at the given index is a pipe that separates two cells, which an escaped pipe and the character of a formatting code are not.
     */
    private static boolean isCellSeparator(@NotNull String line, int index) {
        return (line.charAt(index) == VERTICAL_BAR_CHAR) && !isCharacterEscaped(line, index) && !isFormattingCodeCharacter(line, index);
    }

    private static boolean containsCellSeparator(@NotNull String line) {
        for (int i = 0; i < line.length(); i++) {
            if (isCellSeparator(line, i)) return true;
        }
        return false;
    }

    /**
     * @return A new list with the trimmed cells, which always has at least one.
     */
    @NotNull
    private static List<String> splitAtPipes(@NotNull String line) {
        List<String> cells = new ArrayList<>();
        int cellStart = 0;
        for (int i = 0; i < line.length(); i++) {
            if (!isCellSeparator(line, i)) continue;
            cells.add(line.substring(cellStart, i).trim());
            cellStart = i + 1;
        }
        cells.add(line.substring(cellStart).trim());
        return cells;
    }

}
