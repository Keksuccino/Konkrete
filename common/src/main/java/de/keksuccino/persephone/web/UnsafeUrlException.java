package de.keksuccino.persephone.web;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;

/**
 * Thrown when a URL gets blocked, because it could do something nobody expects from a normal web link, like starting a program or reaching devices in the network of the user.
 */
public final class UnsafeUrlException extends IOException {

    UnsafeUrlException(@NotNull String message) {
        super(message);
    }

}
