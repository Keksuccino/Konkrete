package de.keksuccino.persephone.markdown;

import de.keksuccino.persephone.text.TextLines;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Reads Markdown text without rendering it. {@link MarkdownRenderer} understands the same syntax.
 *
 * <pre>{@code
 * MarkdownDocument document = MarkdownParser.parse("# News\nWe have **cats** now!");
 * player.sendSystemMessage(document.toComponent());
 * }</pre>
 *
 * <p>Works in every thread and also on dedicated servers. The time it takes only grows with the length of the text, no matter what is in it, and broken Markdown is just text.</p>
 *
 * <p>The renderer changes a few things before it parses a text: {@code %n%} and a typed {@code \n} (a backslash and an "n") become line breaks, and {@code <br>} disappears. The parser doesn't do
 * that, so replace them first if a text has to give the same result here.</p>
 *
 * <h2>Inside of lines</h2>
 * <pre>
 * **bold** __bold__           *italic* _italic_         ***bold and italic***
 * ~~struck through~~ ~this~   ++underlined++            `code`
 * [link](https://example.com)                           a web link
 * [text](click:id) [text](hover:id)                     events for {@link MarkdownEventHandler}
 * %#FF0000%red text%#%                                  #RGB, #RRGGBB, #RRGGBBAA and the color names of CSS, like %#red%
 * %!!minecraft:uniform%text in another font%!!%
 * §a &amp;a §l                                              Minecraft's formatting codes, and the ones of {@link de.keksuccino.persephone.text.CustomFormattingCodes} with §
 * ;;**plain** text;;                                    shows Markdown as it is
 * \*                                                    shows the character itself, works for \ ` * _ { } [ ] ( ) # + - . ! | &gt; ~ ^
 * </pre>
 * <p>Formats can be inside of each other, and stay normal text without an end. All of them except for code and links can go over several lines. Underscores inside of words like {@code my_cool_name}
 * are normal text.</p>
 *
 * <h2>At the start of lines</h2>
 * <pre>
 * # Headline                  the biggest one, ## and ### are smaller. An empty line below it disappears.
 * - List item                 2 spaces in front of the marker for every deeper level, up to 10 levels
 * + * ~ 1. 1)                 other list items, see {@link MarkdownExtensions}
 * &gt; Quote                     goes on until an empty line, also if the next lines don't start with &gt;
 * &gt; [!NOTE]                   callout, also TIP, IMPORTANT, WARNING and CAUTION, see {@link MarkdownExtensions}
 * ---                         separator
 * ![caption](source)          image, see {@link MarkdownImageLoader}
 * [![caption](source)](link)  image with a link
 * </pre>
 * <p>In a quote, only the lines without a {@code >} can be headlines, list items and so on.</p>
 *
 * <h2>Blocks</h2>
 * <pre>
 * ```                         code, until the next line with ```. The first line can also have the name of a language.
 * ;;;                         plain text, until the next line with ;;;
 * ^^^                         centered lines, until the next line with ^^^
 * |||                         lines on the right, until the next line with |||
 *
 * | Name  | Price |           table. The colons in the second line decide where the cells are: |:---| left, |:---:| centered, |---:| right.
 * |:------|------:|           Cells can contain everything that works inside of lines, and \| for a pipe.
 * | Bread | 5     |
 * </pre>
 */
public final class MarkdownParser {

    private MarkdownParser() {
    }

    /**
     * Parses the text without any {@link MarkdownExtensions}.
     */
    @NotNull
    public static MarkdownDocument parse(@NotNull String text) {
        return parse(text, MarkdownExtensions.NONE);
    }

    /**
     * Parses the text with the given {@link MarkdownExtensions}. To get the same result as a {@link MarkdownRenderer}, use the same ones here.
     *
     * @param text lines can end with all common line breaks
     */
    @NotNull
    public static MarkdownDocument parse(@NotNull String text, @NotNull MarkdownExtensions extensions) {
        return MarkdownDocumentBuilder.build(MarkdownFragmentParser.parse(TextLines.normalizeLineBreaks(text), true, extensions));
    }

    /**
     * Returns the alignment of every line of the text, which {@code ^^^} and {@code |||} change. Useful for text editors that show it.
     *
     * <p>This doesn't look for tables, so a line with nothing but {@code |||} always counts as a marker, even if it would be a row of a table.</p>
     *
     * @return One element per line. NULL for the lines with the markers.
     */
    @Nullable
    public static MarkdownAlignment @NotNull [] getLineAlignments(@NotNull String text) {
        return MarkdownFragmentParser.getLineAlignments(TextLines.normalizeLineBreaks(text));
    }

}
