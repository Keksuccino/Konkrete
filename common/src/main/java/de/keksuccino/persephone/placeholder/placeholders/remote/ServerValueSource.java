package de.keksuccino.persephone.placeholder.placeholders.remote;

import org.jetbrains.annotations.NotNull;

import java.util.concurrent.CompletableFuture;

/**
 * A way to ask the server for the values of placeholders. Only gets used in the main thread of the client.
 */
public interface ServerValueSource<Q> {

    /**
     * @return If the current server can answer. Gets asked all the time, so this has to be fast.
     */
    boolean isAvailable();

    /**
     * @return Has to complete in the main thread. The value is empty if the server has none. If it fails, placeholders keep their old value and ask again some seconds later.
     */
    @NotNull
    CompletableFuture<String> request(@NotNull Q query);

}
