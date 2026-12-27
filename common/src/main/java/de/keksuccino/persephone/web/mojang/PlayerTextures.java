package de.keksuccino.persephone.web.mojang;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.net.URI;

/**
 * What a player looks like. The textures themselves are PNG images.
 *
 * @param skin NULL if the player uses one of the default skins.
 * @param slim If the skin is made for the player model with thin arms.
 * @param cape NULL if the player has no cape.
 * @param elytra NULL if the player has no own texture for that. Minecraft uses the one of the cape then.
 */
public record PlayerTextures(@NotNull PlayerProfile profile, @Nullable URI skin, boolean slim, @Nullable URI cape, @Nullable URI elytra) {
}
