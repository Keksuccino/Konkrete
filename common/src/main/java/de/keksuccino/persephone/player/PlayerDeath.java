package de.keksuccino.persephone.player;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;

/**
 * A death of the player, see {@link PlayerDeaths}.
 *
 * @param message The death message, like it is in the chat.
 * @param plainText The message without formatting, in the language the game had at that time.
 * @param json The message as JSON. Already gets created when the player dies, because items in the message can't get converted anymore after leaving the world.
 */
public record PlayerDeath(@NotNull Component message, @NotNull String plainText, @NotNull String json, @NotNull ResourceKey<Level> dimension, @NotNull Vec3 position) {
}
