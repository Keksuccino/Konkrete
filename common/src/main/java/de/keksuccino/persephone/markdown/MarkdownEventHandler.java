package de.keksuccino.persephone.markdown;

import de.keksuccino.persephone.web.LinkOpener;
import org.jetbrains.annotations.NotNull;

/**
 * Decides what happens when someone clicks or hovers parts of a text. Everything runs in the main thread.
 *
 * <p>For texts from other players or servers, {@link #onLinkClicked(String)} should show the link and ask before it opens it. Minecraft's {@link net.minecraft.client.gui.screens.ConfirmLinkScreen}
 * does that.</p>
 */
public interface MarkdownEventHandler {

    /** Opens links and ignores all events. */
    MarkdownEventHandler DEFAULT = new MarkdownEventHandler() {};

    /**
     * Someone clicked a link like {@code [text](https://example.com)}. By default, it opens in the browser if it is a link that is safe to open, see {@link LinkOpener}.
     *
     * <p>Own handlers should also open links with {@link LinkOpener#openQuietly(String)}, or only open what {@link LinkOpener#parse(String)} returns. Whoever wrote the text decides what the link is,
     * so it could also be a local file that runs code when the system opens it.</p>
     *
     * @param link What stands between the round brackets, the way it got typed. Nothing checked it.
     */
    default void onLinkClicked(@NotNull String link) {
        LinkOpener.openQuietly(link);
    }

    /**
     * Someone clicked text like {@code [text](click:some_id)}. Nothing happens by default.
     *
     * @param eventId What stands behind {@code click:}. Everybody who writes a text can use every ID, so ignore the ones you don't know, and never let IDs in texts from other players or servers do
     *                something important.
     */
    default void onTextClicked(@NotNull String eventId) {
    }

    /**
     * The mouse just entered text like {@code [text](hover:some_id)}. Nothing happens by default. Doesn't get called again before the mouse left all texts with that ID. There is no event for leaving
     * a text.
     *
     * @param eventId What stands behind {@code hover:}. Everybody who writes a text can use every ID, so ignore the ones you don't know.
     */
    default void onTextHovered(@NotNull String eventId) {
    }

}
