package de.keksuccino.persephone.markdown.style;

/**
 * The colors that {@link MarkdownLook#NEUTRAL} follows, so texts with that look fit to the rest of a GUI. The methods get called in every frame, so a theme can change at any time.
 *
 * <p>All colors are ARGB. By default, they fit to dark backgrounds.</p>
 */
public interface MarkdownTheme {

    MarkdownTheme DEFAULT = new MarkdownTheme() {};

    default int textColor() {
        return 0xFFFFFFFF;
    }

    /**
     * What is behind the text. It doesn't get drawn, but text that should be less visible than normal text gets closer to it.
     */
    default int backgroundColor() {
        return 0xFF262626;
    }

    /** Links and other things that should stand out. */
    default int accentColor() {
        return 0xFF64A5EC;
    }

    default int infoColor() {
        return 0xFF0381FF;
    }

    default int successColor() {
        return 0xFF31CE05;
    }

    default int warningColor() {
        return 0xFFE59B12;
    }

    default int errorColor() {
        return 0xFFED4545;
    }

    /**
     * The markers in front of list items.
     *
     * @param level From 1 to 3. Deeper levels have the color of the third one.
     */
    default int listMarkerColor(int level) {
        return switch (level) {
            case 1 -> 0xFF3E86A0;
            case 2 -> 0xFFAD6C79;
            default -> 0xFFAA823F;
        };
    }

    /**
     * Corners never get rounder than this in styles with {@link MarkdownStyle#smoothCorners}, so 0 turns them off.
     */
    default float maxCornerRadius() {
        return 6.0F;
    }

}
