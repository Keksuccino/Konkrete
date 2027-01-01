package de.keksuccino.persephone.hud.check;

import org.jetbrains.annotations.NotNull;

/**
 * One method of the game.
 *
 * @param owner The internal name of its class, like {@code net/minecraft/client/gui/Hud}.
 * @param name The name of the method.
 * @param descriptor The descriptor of the method.
 */
record MethodId(@NotNull String owner, @NotNull String name, @NotNull String descriptor) {
}
