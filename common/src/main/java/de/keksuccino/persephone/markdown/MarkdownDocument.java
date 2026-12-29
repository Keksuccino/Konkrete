package de.keksuccino.persephone.markdown;

import de.keksuccino.persephone.web.LinkOpener;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import java.net.URI;
import java.util.List;

/**
 * What a Markdown text says, without anything about how it looks. {@link MarkdownParser#parse(String, MarkdownExtensions)} creates it.
 *
 * @param lines The lines of the text. A table and an image are a single line. Not everything from the text is in here, so use {@link Line#sourceLine()} for the number of a line and not its index in
 *              the list. Missing are the lines with the markers of blocks, like the ones around a code block, the first empty line below a headline, and empty lines at the end of the text. Only the
 *              marker line of a callout is in here, as {@link LineType#CALLOUT}.
 */
public record MarkdownDocument(@NotNull @Unmodifiable List<Line> lines) {

    /**
     * Converts the text to a component for everything that only shows normal text, like chat messages and tooltips. Bold, italic, struck through and underlined text, colors, fonts and web links work like in
     * a {@link MarkdownRenderer}. Headlines are bold, list items and quotes get a character in front of them, code is gray, the cells of tables are separated by lines, and images show their alternative text.
     * Texts with click and hover events are normal text in here.
     */
    @NotNull
    public Component toComponent() {
        MutableComponent component = Component.empty();
        for (int i = 0; i < this.lines.size(); i++) {
            if (i > 0) component.append("\n");
            this.lines.get(i).appendTo(component);
        }
        return component;
    }

    /**
     * Same as {@link #toComponent()}, but only the text.
     */
    @NotNull
    public String toPlainText() {
        return this.toComponent().getString();
    }

    /**
     * @param type what the line is
     * @param level From 1 to 3 for headlines, where 1 is the biggest one. From 1 to 10 for list items, where 1 is not inside of another item. 0 for everything else.
     * @param marker what the list item starts with. {@link MarkdownListMarker#NONE} for everything else.
     * @param number the number of a numbered list item the way it got typed, like {@code 1.}. NULL for everything else.
     * @param quote the quote or callout the line is a part of. All of its lines have the same object. NULL for all other lines, and also for tables in quotes.
     * @param sourceLine the index of the line in the text, starting at 0
     * @param spans the text of the line. Empty for lines without text, like separators, tables and images. Lines with nothing but spaces also count as that.
     * @param table only there for the type {@link LineType#TABLE}, otherwise NULL
     * @param image only there for the type {@link LineType#IMAGE}, otherwise NULL. Images in tables are in their {@link Cell}.
     */
    public record Line(@NotNull LineType type, int level, @NotNull MarkdownListMarker marker, @Nullable String number, @NotNull MarkdownAlignment alignment, @Nullable Quote quote, int sourceLine, @NotNull @Unmodifiable List<Span> spans, @Nullable Table table, @Nullable Image image) {

        private void appendTo(@NotNull MutableComponent component) {
            if (this.quote != null) component.append(Component.literal("▎ ").withStyle(ChatFormatting.DARK_GRAY));
            switch (this.type) {
                case HEADLINE -> component.append(toComponent(this.spans).withStyle(ChatFormatting.BOLD));
                case LIST_ITEM -> component.append("  ".repeat(this.level - 1) + ((this.number != null) ? this.number : "•") + " ").append(toComponent(this.spans));
                case CALLOUT -> {
                    if ((this.quote != null) && (this.quote.callout() != null)) component.append(Component.translatable(this.quote.callout().getLabelKey()).withStyle(ChatFormatting.BOLD));
                }
                case CODE_BLOCK -> component.append(toComponent(this.spans).withStyle(ChatFormatting.GRAY));
                case SEPARATOR -> component.append(Component.literal("——————————").withStyle(ChatFormatting.DARK_GRAY));
                case TABLE -> {
                    if (this.table != null) this.table.appendTo(component);
                }
                case IMAGE -> {
                    if (this.image != null) component.append(this.image.toComponent());
                }
                case TEXT, BLANK -> component.append(toComponent(this.spans));
            }
        }

    }

    /**
     * What a line is. There is no type for quotes, because their lines can also be something else than text, like list items. {@link Line#quote()} tells if a line is part of a quote.
     */
    public enum LineType {

        TEXT,
        HEADLINE,
        LIST_ITEM,
        /** The line with the marker of a callout, like {@code > [!NOTE]}. It has no text. */
        CALLOUT,
        CODE_BLOCK,
        TABLE,
        IMAGE,
        SEPARATOR,
        /** An empty line, or one with nothing but spaces. */
        BLANK

    }

    /**
     * @param callout NULL if it's a normal quote
     */
    public record Quote(@Nullable MarkdownCalloutType callout) {

        /**
         * Quotes that look the same are still different ones.
         */
        @Override
        public boolean equals(Object other) {
            return this == other;
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(this);
        }

    }

    /**
     * A part of a line that has the same format everywhere.
     *
     * @param style bold, italic, struck through, underlined and obfuscated text, the color and the font. Nothing about links, code and headlines.
     * @param code if this is code inside of a line. Lines of code blocks have their own {@link LineType}.
     */
    public record Span(@NotNull String text, @NotNull Style style, boolean code, @Nullable Link link) {
    }

    /**
     * @param target the URL, or the ID for events
     */
    public record Link(@NotNull LinkType type, @NotNull String target) {
    }

    public enum LinkType {

        URL,
        /** {@code [text](click:some_id)} */
        CLICK_EVENT,
        /** {@code [text](hover:some_id)} */
        HOVER_EVENT

    }

    /**
     * @param source what stands between the round brackets, usually a URL
     * @param altText empty if there is none
     */
    public record Image(@NotNull String source, @NotNull String altText, @Nullable Link link) {

        @NotNull
        private MutableComponent toComponent() {
            return withLink(Component.literal(this.altText), this.link);
        }

    }

    /**
     * @param rows the first one is the header. The other ones never have more cells than it, but they can have less.
     */
    public record Table(@NotNull @Unmodifiable List<List<Cell>> rows) {

        private void appendTo(@NotNull MutableComponent component) {
            for (int row = 0; row < this.rows.size(); row++) {
                if (row > 0) component.append("\n");
                List<Cell> cells = this.rows.get(row);
                for (int i = 0; i < cells.size(); i++) {
                    if (i > 0) component.append(Component.literal(" | ").withStyle(ChatFormatting.DARK_GRAY));
                    MutableComponent text = (cells.get(i).image() != null) ? cells.get(i).image().toComponent() : toComponent(cells.get(i).spans());
                    component.append((row == 0) ? text.withStyle(ChatFormatting.BOLD) : text);
                }
            }
        }

    }

    /**
     * @param image NULL if the cell has text
     */
    public record Cell(@NotNull MarkdownAlignment alignment, @NotNull @Unmodifiable List<Span> spans, @Nullable Image image) {
    }

    @NotNull
    private static MutableComponent toComponent(@NotNull List<Span> spans) {
        MutableComponent component = Component.empty();
        for (Span span : spans) {
            MutableComponent text = Component.literal(span.text()).setStyle(span.style());
            if (span.code() && (span.style().getColor() == null)) text.withStyle(ChatFormatting.GRAY);
            component.append(withLink(text, span.link()));
        }
        return component;
    }

    /**
     * Minecraft asks the player before it opens a link.
     */
    @NotNull
    private static MutableComponent withLink(@NotNull MutableComponent text, @Nullable Link link) {
        if ((link == null) || (link.type() != LinkType.URL)) return text;
        URI uri = LinkOpener.parse(link.target());
        if (uri == null) return text;
        return text.withStyle(style -> style.withUnderlined(true).withColor((style.getColor() != null) ? style.getColor() : TextColor.fromLegacyFormat(ChatFormatting.BLUE)).withClickEvent(new ClickEvent.OpenUrl(uri)));
    }

}
