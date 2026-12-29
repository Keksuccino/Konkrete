package de.keksuccino.persephone.web.mojang;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.net.URI;

/**
 * What a player looks like. Only has the URLs of the textures, which lead to PNG images. {@link de.keksuccino.persephone.rendering.texture.ImageTexture#ofUrl(String)} can load them.
 *
 * @param profile The UUID and the current name of the player.
 * @param skin NULL if the player uses one of the default skins. {@link net.minecraft.client.resources.DefaultPlayerSkin#get(java.util.UUID)} knows which one.
 * @param slim If the skin is made for the player model with thin arms. Always FALSE if the skin is NULL, even if the default skin of the player has thin arms.
 * @param cape NULL if the player has no cape.
 * @param elytra NULL if the player has no own texture for that. Minecraft uses the one of the cape then.
 */
public record PlayerTextures(@NotNull PlayerProfile profile, @Nullable URI skin, boolean slim, @Nullable URI cape, @Nullable URI elytra) {
}
