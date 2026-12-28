package de.keksuccino.persephone.markdown;

import de.keksuccino.persephone.web.LinkOpener;
import org.jetbrains.annotations.NotNull;

/**
 * Decides what happens when someone clicks or hovers parts of a text. Everything runs in the main thread.
 *
 * <p>For texts from other players or servers, {@link #onLinkClicked(String)} should show the link and ask before it opens it.</p>
 */
public interface MarkdownEventHandler {

    /** Opens links and ignores all events. */
    MarkdownEventHandler DEFAULT = new MarkdownEventHandler() {};

    /**
     * Someone clicked a link like {@code [text](https://example.com)}. By default, it opens in the browser if it is a link that is safe to open, see {@link LinkOpener}.
     */
    default void onLinkClicked(@NotNull String link) {
        LinkOpener.openQuietly(link);
    }

    /**
     * Someone clicked text like {@code [text](click:some_id)}.
     */
    default void onTextClicked(@NotNull String eventId) {
    }

    /**
     * The mouse just entered text like {@code [text](hover:some_id)}. Doesn't get called again before it left all texts with that ID.
     */
    default void onTextHovered(@NotNull String eventId) {
    }

}
