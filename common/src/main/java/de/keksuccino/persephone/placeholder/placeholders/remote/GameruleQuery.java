package de.keksuccino.persephone.placeholder.placeholders.remote;

import org.jetbrains.annotations.Nullable;

/**
 * Asks the server for a game rule. Gets sent as JSON, so renaming anything here breaks the connection to other versions of Persephone.
 *
 * @param name See {@link de.keksuccino.persephone.placeholder.placeholders.world.GameruleValues}. On the server, this comes from the client, so it can be anything.
 */
public record GameruleQuery(@Nullable String name) {
}
