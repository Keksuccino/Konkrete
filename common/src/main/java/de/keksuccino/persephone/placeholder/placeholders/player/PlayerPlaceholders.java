package de.keksuccino.persephone.placeholder.placeholders.player;

import de.keksuccino.persephone.Persephone;
import de.keksuccino.persephone.placeholder.PlaceholderAvailability;
import de.keksuccino.persephone.placeholder.PlaceholderRegistry;
import de.keksuccino.persephone.placeholder.placeholders.world.ClientStatePlaceholder;
import de.keksuccino.persephone.registry.Category;
import net.minecraft.client.Minecraft;

/**
 * All placeholders about the player that also work outside of worlds. Only for the client.
 */
public final class PlayerPlaceholders {

    private PlayerPlaceholders() {
    }

    public static void registerAll() {
        PlaceholderRegistry.register(Persephone.MOD_ID, new ClientStatePlaceholder("player_name", Category.PLAYER, PlaceholderAvailability.EVERYWHERE, true, () -> Minecraft.getInstance().getUser().getName()).withLegacyIdentifiers("playername"));
        PlaceholderRegistry.register(Persephone.MOD_ID, new ClientStatePlaceholder("player_uuid", Category.PLAYER, PlaceholderAvailability.EVERYWHERE, true, () -> Minecraft.getInstance().getUser().getProfileId().toString()).withLegacyIdentifiers("playeruuid"));
        PlaceholderRegistry.register(Persephone.MOD_ID, new LastDeathMessagePlaceholder());
    }

}
