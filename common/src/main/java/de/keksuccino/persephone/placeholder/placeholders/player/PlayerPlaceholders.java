package de.keksuccino.persephone.placeholder.placeholders.player;

import de.keksuccino.persephone.placeholder.PlaceholderCategory;
import de.keksuccino.persephone.placeholder.PlaceholderRegistry;
import de.keksuccino.persephone.placeholder.placeholders.world.ClientStatePlaceholder;
import net.minecraft.client.Minecraft;

/**
 * All placeholders about the player that also work outside of worlds. Only for the client.
 */
public final class PlayerPlaceholders {

    private PlayerPlaceholders() {
    }

    public static void registerAll() {
        PlaceholderRegistry.register(new ClientStatePlaceholder("playername", PlaceholderCategory.PLAYER, true, () -> Minecraft.getInstance().getUser().getName()));
        PlaceholderRegistry.register(new ClientStatePlaceholder("playeruuid", PlaceholderCategory.PLAYER, true, () -> Minecraft.getInstance().getUser().getProfileId().toString()));
        PlaceholderRegistry.register(new LastDeathMessagePlaceholder());
    }

}
