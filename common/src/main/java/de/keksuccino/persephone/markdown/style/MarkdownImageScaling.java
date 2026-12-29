package de.keksuccino.persephone.markdown.style;

/**
 * How big an image gets drawn. An image that is wider than the text area always shrinks to its width.
 */
public enum MarkdownImageScaling {

    /** As big as the image is. */
    NATIVE,
    /**
     * As the biggest whole multiple of its size that fits into the text area, so two times, three times and so on. That makes pixel art bigger without blurring or bending its pixels.<br>
     * The factor never gets higher than {@link MarkdownStyle#imageMaxScale}, which has to be at least 2. Otherwise images keep their normal size.
     */
    WHOLE_MULTIPLE

}
