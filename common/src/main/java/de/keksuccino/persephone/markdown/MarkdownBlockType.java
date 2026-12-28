package de.keksuccino.persephone.markdown;

import org.jetbrains.annotations.NotNull;

/**
 * The kinds of blocks a text is made of. Every render line is a part of one block, and the style gives every kind its own space above and below.
 */
enum MarkdownBlockType {

    PARAGRAPH,
    HEADLINE,
    LIST_ITEM,
    QUOTE,
    CODE_BLOCK,
    TABLE,
    IMAGE,
    SEPARATOR,
    /** A line without content, which separates the blocks around it. */
    BLANK;

    /**
     * Returns the kind of block the given line is a part of. The first fragment of a line decides, because the things that make a block start a line.
     */
    @NotNull
    static MarkdownBlockType of(@NotNull MarkdownTextLine line) {
        if (line.fragments.isEmpty()) return BLANK;
        MarkdownTextFragment first = line.fragments.getFirst();
        if (first.table != null) return TABLE;
        if (first.image != null) return IMAGE;
        if (first.separationLine) return SEPARATOR;
        if ((first.code != null) && first.code.block) return CODE_BLOCK;
        if (first.quote != null) return QUOTE;
        if (first.headlineLevel != 0) return HEADLINE;
        if (first.listLevel > 0) return LIST_ITEM;
        for (MarkdownTextFragment fragment : line.fragments) {
            if (!isBlank(fragment.text)) return PARAGRAPH;
        }
        return BLANK;
    }

    private static boolean isBlank(@NotNull String text) {
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) > ' ') return false;
        }
        return true;
    }

}
