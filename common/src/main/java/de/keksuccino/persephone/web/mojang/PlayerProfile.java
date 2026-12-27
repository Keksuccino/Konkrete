package de.keksuccino.persephone.web.mojang;

import org.jetbrains.annotations.NotNull;
import java.util.UUID;

/**
 * A player with an official Minecraft account.
 *
 * @param uuid Never changes.
 * @param name The current name in its correct upper and lower case. Players can change it.
 */
public record PlayerProfile(@NotNull UUID uuid, @NotNull String name) {
}
