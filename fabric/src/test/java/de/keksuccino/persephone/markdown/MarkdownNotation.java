package de.keksuccino.persephone.markdown;

import de.keksuccino.persephone.markdown.MarkdownDocument.Cell;
import de.keksuccino.persephone.markdown.MarkdownDocument.Image;
import de.keksuccino.persephone.markdown.MarkdownDocument.Line;
import de.keksuccino.persephone.markdown.MarkdownDocument.Link;
import de.keksuccino.persephone.markdown.MarkdownDocument.Quote;
import de.keksuccino.persephone.markdown.MarkdownDocument.Span;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Writes a {@link MarkdownDocument} as short text, so tests can compare whole documents at once.
 *
 * <p>Every line of the document is a line, starting with what it is: {@code h1}, {@code li2 +}, {@code code}, {@code hr}, {@code img}, {@code table}, {@code callout}, {@code blank}. Normal text has nothing.
 * In front of that, {@code q1} is the first quote of the document, and {@code center} and {@code right} are alignments. Text with a format is {@code {format|text}}, with {@code b i u s o} for the decorations,
 * {@code code}, {@code #rrggbb}, {@code @font} and {@code ->target} for links.</p>
 */
final class MarkdownNotation {

    private MarkdownNotation() {
    }

    @NotNull
    static String of(@NotNull MarkdownDocument document) {
        List<Quote> quotes = new ArrayList<>();
        List<String> lines = new ArrayList<>();
        for (Line line : document.lines()) lines.add(ofLine(line, quotes));
        return String.join("\n", lines);
    }

    private static String ofLine(Line line, List<Quote> quotes) {
        StringBuilder text = new StringBuilder();
        if (line.quote() != null) {
            if (!quotes.contains(line.quote())) quotes.add(line.quote());
            text.append('q').append(quotes.indexOf(line.quote()) + 1).append(' ');
        }
        if (line.alignment() != MarkdownAlignment.LEFT) text.append((line.alignment() == MarkdownAlignment.RIGHT) ? "right " : "center ");
        text.append(switch (line.type()) {
            case TEXT -> "";
            case BLANK -> "blank";
            case HEADLINE -> "h" + line.level() + " ";
            case LIST_ITEM -> "li" + line.level() + " " + ((line.number() != null) ? line.number() : line.marker()) + " ";
            case CALLOUT -> "callout " + line.quote().callout();
            case CODE_BLOCK -> "code ";
            case SEPARATOR -> "hr";
            case IMAGE -> ofImage(line.image());
            case TABLE -> "table";
        });
        text.append(ofSpans(line.spans()));
        if (line.table() != null) {
            for (List<Cell> row : line.table().rows()) {
                text.append(" /");
                for (Cell cell : row) text.append(switch (cell.alignment()) {
                    case LEFT -> " <";
                    case CENTERED -> " =";
                    case RIGHT -> " >";
                }).append((cell.image() != null) ? ofImage(cell.image()) : ofSpans(cell.spans()));
            }
        }
        return text.toString();
    }

    private static String ofImage(Image image) {
        return "img " + image.source() + " (" + image.altText() + ")" + ofLink(image.link());
    }

    private static String ofSpans(List<Span> spans) {
        StringBuilder text = new StringBuilder();
        for (Span span : spans) {
            String format = (ofStyle(span.style()) + (span.code() ? " code" : "") + ofLink(span.link())).trim();
            text.append(format.isEmpty() ? span.text() : ("{" + format + "|" + span.text() + "}"));
        }
        return text.toString();
    }

    private static String ofLink(@Nullable Link link) {
        if (link == null) return "";
        return " ->" + switch (link.type()) {
            case URL -> "";
            case CLICK_EVENT -> "click ";
            case HOVER_EVENT -> "hover ";
        } + link.target();
    }

    private static String ofStyle(Style style) {
        String text = (style.isBold() ? "b" : "") + (style.isItalic() ? "i" : "") + (style.isUnderlined() ? "u" : "") + (style.isStrikethrough() ? "s" : "") + (style.isObfuscated() ? "o" : "");
        if (style.getColor() != null) text += String.format(" #%06x", style.getColor().getValue() & 0xFFFFFF);
        if (style.getFont() != Style.EMPTY.getFont()) text += " @" + ((FontDescription.Resource) style.getFont()).id();
        return text;
    }

}
