package de.keksuccino.persephone.markdown;

import net.minecraft.client.resources.language.I18n;
import org.jetbrains.annotations.NotNull;
import java.util.List;
import java.util.Objects;

/**
 * Builds Markdown text line by line, mostly for texts that are localized or contain values.
 *
 * <pre>{@code
 * String text = new MarkdownTextBuilder()
 *         .addLocalizedHeadline(1, "mymod.report.title")
 *         .addLine("Found **" + count + "** problems")
 *         .addTable(List.of(List.of("File", "Size"), List.of("a.txt", "12 KB")), List.of(MarkdownAlignment.LEFT, MarkdownAlignment.RIGHT))
 *         .build();
 * }</pre>
 *
 * <p>Nothing gets escaped, so Markdown works in all texts, also in localized ones and their arguments. <b>Put {@code ;;} around values that can be anything</b>, like the names of files and players,
 * for example {@code addLine("File: ;;" + name + ";;")}. Otherwise, a name like {@code *cat*.txt} changes the format of the text. Formatting codes, line breaks and {@code ;;} in the value itself
 * still work in there.</p>
 *
 * <p>Localized texts use the language of the player, so they only work on the client.</p>
 */
public final class MarkdownTextBuilder {

    private final StringBuilder text = new StringBuilder();

    @NotNull
    public MarkdownTextBuilder addLine(@NotNull String line) {
        this.text.append(Objects.requireNonNull(line)).append('\n');
        return this;
    }

    @NotNull
    public MarkdownTextBuilder addLocalizedLine(@NotNull String key, @NotNull Object... arguments) {
        return this.addLine(I18n.get(key, arguments));
    }

    @NotNull
    public MarkdownTextBuilder addEmptyLine() {
        return this.addLine("");
    }

    /**
     * @param level from 1 for the biggest headlines to 3 for the smallest ones
     */
    @NotNull
    public MarkdownTextBuilder addHeadline(int level, @NotNull String headline) {
        if ((level < 1) || (level > 3)) throw new IllegalArgumentException("Headlines have a level from 1 to 3: " + level);
        return this.addLine("#".repeat(level) + " " + headline);
    }

    @NotNull
    public MarkdownTextBuilder addLocalizedHeadline(int level, @NotNull String key, @NotNull Object... arguments) {
        return this.addHeadline(level, I18n.get(key, arguments));
    }

    /**
     * @param rows The first row is the header and decides how many columns the table has. Pipes in cells need a backslash in front of them, and cells can't have line
     *             breaks, because every row is a single line. Between {@code ;;}, pipes need the backslash as well, but it stays visible there.
     * @param alignments The alignments of the columns. Columns without one are on the left.
     */
    @NotNull
    public MarkdownTextBuilder addTable(@NotNull List<List<String>> rows, @NotNull List<MarkdownAlignment> alignments) {
        if (rows.isEmpty()) return this;
        int columns = rows.getFirst().size();
        for (int row = 0; row < rows.size(); row++) {
            List<String> cells = rows.get(row);
            this.text.append('|');
            for (int column = 0; column < columns; column++) this.text.append(' ').append((column < cells.size()) ? cells.get(column) : "").append(" |");
            this.text.append('\n');
            if (row == 0) this.addTableSeparator(columns, alignments);
        }
        return this;
    }

    private void addTableSeparator(int columns, @NotNull List<MarkdownAlignment> alignments) {
        this.text.append('|');
        for (int column = 0; column < columns; column++) {
            this.text.append(switch ((column < alignments.size()) ? alignments.get(column) : MarkdownAlignment.LEFT) {
                case LEFT -> ":---|";
                case CENTERED -> ":---:|";
                case RIGHT -> "---:|";
            });
        }
        this.text.append('\n');
    }

    @NotNull
    public String build() {
        return this.text.toString();
    }

    @Override
    @NotNull
    public String toString() {
        return this.build();
    }

}
