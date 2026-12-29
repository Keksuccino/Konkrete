package de.keksuccino.persephone.media.subtitle.font.hinting;

import org.jetbrains.annotations.NotNull;

/**
 * Stops a program that is broken or runs too long. It has no stack trace, because nobody needs to know where that happened.
 */
final class InvalidProgramException extends RuntimeException {

    InvalidProgramException(@NotNull String message) {
        super(message, null, false, false);
    }

}
