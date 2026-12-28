package de.keksuccino.persephone.markdown;

import org.jetbrains.annotations.NotNull;

/**
 * The parts of the syntax that are off by default, because they change the meaning of characters that normal texts can contain. {@link MarkdownParser} lists the whole syntax.
 *
 * @param extendedListMarkers if {@code + }, {@code * } and {@code ~ } start list items like {@code - } does
 * @param numberedLists if a number with a {@code .} or {@code )} and a space behind it starts a list item, like {@code 1. } or {@code 2) }
 * @param callouts if a quote whose first line holds nothing but a marker like {@code > [!NOTE]} is a callout
 */
public record MarkdownExtensions(boolean extendedListMarkers, boolean numberedLists, boolean callouts) {

    public static final MarkdownExtensions NONE = new MarkdownExtensions(false, false, false);
    public static final MarkdownExtensions ALL = new MarkdownExtensions(true, true, true);

    @NotNull
    public MarkdownExtensions withExtendedListMarkers(boolean enabled) {
        return new MarkdownExtensions(enabled, this.numberedLists, this.callouts);
    }

    @NotNull
    public MarkdownExtensions withNumberedLists(boolean enabled) {
        return new MarkdownExtensions(this.extendedListMarkers, enabled, this.callouts);
    }

    @NotNull
    public MarkdownExtensions withCallouts(boolean enabled) {
        return new MarkdownExtensions(this.extendedListMarkers, this.numberedLists, enabled);
    }

}
