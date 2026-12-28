package de.keksuccino.persephone.markdown;

import de.keksuccino.persephone.markdown.MarkdownDocument.Cell;
import de.keksuccino.persephone.markdown.MarkdownDocument.Image;
import de.keksuccino.persephone.markdown.MarkdownDocument.Line;
import de.keksuccino.persephone.markdown.MarkdownDocument.LineType;
import de.keksuccino.persephone.markdown.MarkdownDocument.Link;
import de.keksuccino.persephone.markdown.MarkdownDocument.LinkType;
import de.keksuccino.persephone.markdown.MarkdownDocument.Quote;
import de.keksuccino.persephone.markdown.MarkdownDocument.Span;
import de.keksuccino.persephone.markdown.MarkdownDocument.Table;
import net.minecraft.network.chat.Style;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Turns the fragments of the parser into a {@link MarkdownDocument}, which joins the words of a line again.
 */
final class MarkdownDocumentBuilder {

    /** Fragments share the object of their quote, and so do the lines of the document. */
    private final Map<MarkdownQuoteContext, Quote> quotes = new IdentityHashMap<>();

    private MarkdownDocumentBuilder() {
    }

    @NotNull
    static MarkdownDocument build(@NotNull List<MarkdownTextFragment> fragments) {
        MarkdownDocumentBuilder builder = new MarkdownDocumentBuilder();
        List<Line> lines = new ArrayList<>();
        int lineStart = 0;
        for (int i = 0; i < fragments.size(); i++) {
            if (!fragments.get(i).naturalLineBreakAfter && (i < (fragments.size() - 1))) continue;
            lines.add(builder.buildLine(fragments.subList(lineStart, i + 1)));
            lineStart = i + 1;
        }
        return new MarkdownDocument(Collections.unmodifiableList(lines));
    }

    @NotNull
    private Line buildLine(@NotNull List<MarkdownTextFragment> fragments) {
        // The first fragment can be an empty one in front of a marker, but it knows everything about its line
        MarkdownTextFragment first = fragments.getFirst();
        Quote quote = (first.quote != null) ? this.quotes.computeIfAbsent(first.quote, context -> new Quote(context.calloutType)) : null;
        boolean noText = (first.table != null) || (first.image != null) || first.separationLine;
        List<Span> spans = noText ? List.of() : buildSpans(fragments);
        LineType type = getType(first, spans);
        int level = (type == LineType.HEADLINE) ? first.headlineLevel : (type == LineType.LIST_ITEM) ? first.listLevel : 0;
        MarkdownListMarker marker = (type == LineType.LIST_ITEM) ? first.listMarker : MarkdownListMarker.NONE;
        String number = (type == LineType.LIST_ITEM) ? first.listNumber : null;
        Table table = (first.table != null) ? buildTable(first.table) : null;
        return new Line(type, level, marker, number, first.alignment, quote, first.sourceLine, spans, table, buildImage(first));
    }

    @NotNull
    private static LineType getType(@NotNull MarkdownTextFragment first, @NotNull List<Span> spans) {
        if (first.table != null) return LineType.TABLE;
        if (first.image != null) return LineType.IMAGE;
        if (first.separationLine) return LineType.SEPARATOR;
        if (first.calloutMarker) return LineType.CALLOUT;
        if ((first.code != null) && first.code.block) return LineType.CODE_BLOCK;
        if (first.headlineLevel != 0) return LineType.HEADLINE;
        if (first.listLevel > 0) return LineType.LIST_ITEM;
        return spans.isEmpty() ? LineType.BLANK : LineType.TEXT;
    }

    @NotNull
    private static Table buildTable(@NotNull MarkdownTableContext table) {
        List<List<Cell>> rows = new ArrayList<>(table.rows.size());
        for (MarkdownTableContext.Row row : table.rows) {
            List<Cell> cells = new ArrayList<>(row.cells.size());
            for (MarkdownTableContext.Cell cell : row.cells) cells.add(buildCell(cell));
            rows.add(Collections.unmodifiableList(cells));
        }
        return new Table(Collections.unmodifiableList(rows));
    }

    @NotNull
    private static Cell buildCell(@NotNull MarkdownTableContext.Cell cell) {
        Image image = cell.fragments.isEmpty() ? null : buildImage(cell.fragments.getFirst());
        return new Cell(cell.alignment, buildSpans(cell.fragments), image);
    }

    @Nullable
    private static Image buildImage(@NotNull MarkdownTextFragment fragment) {
        return (fragment.image != null) ? new Image(fragment.image.source, fragment.image.altText, buildLink(fragment.link)) : null;
    }

    /**
     * Joins all neighbors with the same format.
     *
     * @return Empty if there is nothing but spaces.
     */
    @NotNull
    private static List<Span> buildSpans(@NotNull List<MarkdownTextFragment> fragments) {
        List<Span> spans = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        MarkdownTextFragment current = null;
        Style currentStyle = Style.EMPTY;
        for (MarkdownTextFragment fragment : fragments) {
            if (fragment.text.isEmpty()) continue;
            Style style = MarkdownFragmentText.buildTypedStyle(fragment);
            if ((current != null) && ((current.link != fragment.link) || (current.code != fragment.code) || !currentStyle.equals(style))) {
                // The space behind a word is in the fragment of the word, also if the format of the word ends in front of it. The line below a link must not reach into that space.
                int end = text.length();
                while (endsVisibly(current, fragment) && (end > 0) && (text.charAt(end - 1) == ' ')) end--;
                if (end > 0) spans.add(buildSpan(text.substring(0, end), current, currentStyle));
                text.delete(0, end);
                if (!text.isEmpty() && endsVisibly(fragment, current)) {
                    spans.add(new Span(text.toString(), Style.EMPTY, false, null));
                    text.setLength(0);
                }
            }
            text.append(fragment.text);
            current = fragment;
            currentStyle = style;
        }
        boolean blank = spans.isEmpty() && text.toString().isBlank();
        if ((current != null) && !blank) spans.add(buildSpan(text.toString(), current, currentStyle));
        return Collections.unmodifiableList(spans);
    }

    /**
     * If the fragment has a format that would also be visible on spaces, and its neighbor doesn't have it.
     */
    private static boolean endsVisibly(@NotNull MarkdownTextFragment fragment, @NotNull MarkdownTextFragment neighbor) {
        if (((fragment.link != null) && (fragment.link != neighbor.link)) || ((fragment.code != null) && (fragment.code != neighbor.code))) return true;
        return (fragment.underlined && !neighbor.underlined) || (fragment.strikethrough && !neighbor.strikethrough);
    }

    @NotNull
    private static Span buildSpan(@NotNull String text, @NotNull MarkdownTextFragment fragment, @NotNull Style style) {
        return new Span(text, style, (fragment.code != null) && !fragment.code.block, buildLink(fragment.link));
    }

    @Nullable
    private static Link buildLink(@Nullable MarkdownLink link) {
        if (link == null) return null;
        LinkType type = switch (link.type) {
            case URL -> LinkType.URL;
            case CLICK_EVENT -> LinkType.CLICK_EVENT;
            case HOVER_EVENT -> LinkType.HOVER_EVENT;
        };
        return new Link(type, link.target);
    }

}
