package de.keksuccino.persephone.rendering.font;

import java.awt.Font;

/**
 * The versions of a font that can have files of their own. The ordinal is a set of flags: 1 for bold and 2 for italic. The glyph cache and the layouts depend on that, so the order must never change.
 */
enum FontVariant {

    PLAIN(Font.PLAIN),
    BOLD(Font.BOLD),
    ITALIC(Font.ITALIC),
    BOLD_ITALIC(Font.BOLD | Font.ITALIC);

    static final int COUNT = 4;
    static final int BOLD_FLAG = 1;
    static final int ITALIC_FLAG = 2;

    private static final int[] AWT_STYLES = {PLAIN.awtStyle, BOLD.awtStyle, ITALIC.awtStyle, BOLD_ITALIC.awtStyle};

    private final int awtStyle;

    FontVariant(int awtStyle) {
        this.awtStyle = awtStyle;
    }

    static int awtStyle(int variant) {
        return AWT_STYLES[variant];
    }

}
