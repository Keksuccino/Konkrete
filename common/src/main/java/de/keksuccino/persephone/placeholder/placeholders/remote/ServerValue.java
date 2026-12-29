package de.keksuccino.persephone.placeholder.placeholders.remote;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The answer of the server to a query of a placeholder. Gets sent as JSON, so renaming anything here breaks the connection to other versions of Persephone.
 *
 * @param text Empty if there is no value, and also if the player isn't allowed to know it, so clients can't tell the difference.
 */
public record ServerValue(@NotNull String text) {

    public static final ServerValue EMPTY = new ServerValue("");

    @NotNull
    public static ServerValue of(@Nullable String text) {
        return (text != null) ? new ServerValue(text) : EMPTY;
    }

}
