package de.keksuccino.persephone.markdown;

import com.mojang.serialization.JavaOps;
import de.keksuccino.persephone.web.LinkOpener;
import de.keksuccino.persephone.web.WebUrls;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.StringUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import java.net.URI;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * What a Markdown text says, without anything about how it looks. {@link MarkdownParser#parse(String, MarkdownExtensions)} creates it.
 *
 * @param lines The lines of the text. A table and an image are a single line. Not everything from the text is in here, so use {@link Line#sourceLine()} for the number of a line and not its index in
 *              the list. Missing are the lines with the markers of blocks, like the ones around a code block, the first empty line below a headline, and empty lines at the end of the text. Only the
 *              marker line of a callout is in here, as {@link LineType#CALLOUT}.
 */
public record MarkdownDocument(@NotNull @Unmodifiable List<Line> lines) {

    /** Minecraft can't send a component if one of its texts needs more than 65535 bytes. A character needs up to 3 of them. */
    private static final int MAX_TEXT_LENGTH = 65535 / 3;

    /**
     * Converts the text to a component for everything that only shows normal text, like chat messages and tooltips. Bold, italic, struck through and underlined text, colors, fonts and web links work like in
     * a {@link MarkdownRenderer}. Headlines are bold, list items and quotes get a character in front of them, code is gray, the cells of tables are separated by lines, and images show their alternative text.
     * Texts with click and hover events are normal text in here.
     *
     * <p>Mail links are also normal text, because Minecraft only accepts web links in components. If the text of such a link isn't the mail address itself, the address stands behind it, like in
     * {@code Write me (me@example.com)}. Extremely long web links also become normal text.</p>
     *
     * <p>Clients can always read the component, no matter what is in the text. Only the size can still be a problem: Minecraft limits how big whole components can be, and the limits for items, signs
     * and books are a lot smaller than the one for chat messages. So limit the length of texts that come from players.</p>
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
                case LIST_ITEM -> component.append(literal("  ".repeat(this.level - 1) + ((this.number != null) ? this.number : "•") + " ")).append(toComponent(this.spans));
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
            return MarkdownDocument.toComponent(List.of(new Span(this.altText, Style.EMPTY, false, this.link)));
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
        int start = 0;
        while (start < spans.size()) {
            Link link = spans.get(start).link();
            int end = findLinkEnd(spans, start);
            appendSpans(component, spans.subList(start, end), link);
            start = end;
        }
        return component;
    }

    /**
     * Finds all spans that belong to the same link, because parts of its text can have different formats.
     *
     * @return The index behind the last span with the same link as the first one. If that has no link, all following ones without a link count.
     */
    private static int findLinkEnd(@NotNull List<Span> spans, int start) {
        Link link = spans.get(start).link();
        int end = start + 1;
        while (end < spans.size()) {
            // The space between two parts of a link can be a span of its own, which has no link
            boolean space = (link != null) && (spans.get(end).link() == null) && spans.get(end).text().isBlank() && ((end + 1) < spans.size());
            int next = space ? (end + 1) : end;
            if (!Objects.equals(link, spans.get(next).link())) break;
            end = next + 1;
        }
        return end;
    }

    /**
     * @param link The link of these spans, or NULL if they have none.
     */
    private static void appendSpans(@NotNull MutableComponent component, @NotNull List<Span> spans, @Nullable Link link) {
        URI uri = ((link != null) && (link.type() == LinkType.URL)) ? LinkOpener.parse(link.target()) : null;
        boolean clickable = (uri != null) && isAllowedInComponents(uri);
        for (Span span : spans) {
            MutableComponent text = literal(span.text()).setStyle(hasUsableFont(span.style()) ? span.style() : span.style().withFont(null));
            if (span.code() && (span.style().getColor() == null)) text.withStyle(ChatFormatting.GRAY);
            component.append((clickable && (span.link() != null)) ? withLink(text, uri) : text);
        }
        if ((uri != null) && "mailto".equals(uri.getScheme())) appendMailAddress(component, spans, uri);
    }

    /**
     * Clients can't read components with other links than web links, and lose their connection if they get one. Minecraft doesn't check that when it sends or saves a component, so this uses the check
     * for reading them. It can't send very long links either, see {@link #MAX_TEXT_LENGTH}.
     */
    private static boolean isAllowedInComponents(@NotNull URI uri) {
        String link = uri.toString();
        return (link.length() <= MAX_TEXT_LENGTH) && ExtraCodecs.UNTRUSTED_URI.parse(JavaOps.INSTANCE, link).isSuccess();
    }

    /**
     * Minecraft asks the player before it opens a link.
     */
    @NotNull
    private static MutableComponent withLink(@NotNull MutableComponent text, @NotNull URI uri) {
        return text.withStyle(style -> style.withUnderlined(true).withColor((style.getColor() != null) ? style.getColor() : TextColor.fromLegacyFormat(ChatFormatting.BLUE)).withClickEvent(new ClickEvent.OpenUrl(uri)));
    }

    /**
     * Nobody can click mail links in components, so players have to see the address. Does nothing if it's the text of the link already.
     */
    private static void appendMailAddress(@NotNull MutableComponent component, @NotNull List<Span> linkSpans, @NotNull URI uri) {
        String address = getMailAddress(uri);
        String text = linkSpans.stream().map(Span::text).collect(Collectors.joining());
        if (address.isBlank() || address.equalsIgnoreCase(text.strip())) return;
        component.append(literal(text.isBlank() ? address : (" (" + address + ")")));
    }

    /**
     * @return The address without escaped characters, or an empty text if the link has none.
     */
    @NotNull
    private static String getMailAddress(@NotNull URI uri) {
        // Escaped separators belong to the text of a field, so the parts must not get decoded earlier
        String[] addressAndFields = uri.getRawSchemeSpecificPart().split("\\?", 2);
        String address = addressAndFields[0];
        if (address.isEmpty() && (addressAndFields.length > 1)) {
            // It can also be in a field, like in "mailto:?to=me@example.com"
            address = Arrays.stream(addressAndFields[1].split("&")).filter(field -> field.regionMatches(true, 0, "to=", 0, 3)).findFirst().map(field -> field.substring(3)).orElse("");
        }
        // Escaped line breaks and formatting codes must not come back, or a chat message could contain a line that looks like it's from another player
        return StringUtil.filterText(WebUrls.decode(address)).strip();
    }

    /**
     * Minecraft can only send normal fonts. A very long ID can't belong to a real font, but Minecraft couldn't send the component because of it, see {@link #MAX_TEXT_LENGTH}.
     */
    private static boolean hasUsableFont(@NotNull Style style) {
        return (style.getFont() instanceof FontDescription.Resource(Identifier id)) && ((id.getNamespace().length() + id.getPath().length()) < MAX_TEXT_LENGTH);
    }

    /**
     * Splits texts that are too long for Minecraft, see {@link #MAX_TEXT_LENGTH}.
     */
    @NotNull
    private static MutableComponent literal(@NotNull String text) {
        if (text.length() <= MAX_TEXT_LENGTH) return Component.literal(text);
        MutableComponent component = Component.empty();
        int start = 0;
        while (start < text.length()) {
            int end = Math.min(start + MAX_TEXT_LENGTH, text.length());
            // Emojis and some other characters consist of two chars, which have to stay together
            if ((end < text.length()) && Character.isHighSurrogate(text.charAt(end - 1))) end--;
            component.append(Component.literal(text.substring(start, end)));
            start = end;
        }
        return component;
    }

}
