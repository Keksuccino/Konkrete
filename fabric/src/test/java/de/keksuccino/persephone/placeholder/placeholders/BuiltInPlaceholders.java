package de.keksuccino.persephone.placeholder.placeholders;

import de.keksuccino.persephone.Persephone;
import de.keksuccino.persephone.placeholder.Placeholder;
import de.keksuccino.persephone.placeholder.PlaceholderRegistry;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.jetbrains.annotations.NotNull;
import java.util.List;

/**
 * All placeholders of Persephone, registered the same way as in the game, also the ones of the client. Placeholders can't get registered twice or removed, so tests always have to use this instead of registering them on their own.
 */
public final class BuiltInPlaceholders {

    private static final List<Placeholder> PLACEHOLDERS;

    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        try {
            Placeholders.registerAll();
        } catch (NullPointerException ignored) {
            // The last thing this does is to ask the mod loader if this is a client, but there is no mod loader in tests. PlaceholdersTest checks that nothing before that is missing.
        }
        ClientPlaceholders.registerAll();
        PLACEHOLDERS = PlaceholderRegistry.getPlaceholders().stream().filter(placeholder -> PlaceholderRegistry.getRegistration(placeholder.getIdentifier()).modId().equals(Persephone.MOD_ID)).toList();
    }

    private BuiltInPlaceholders() {
    }

    /**
     * Can get called as often as needed.
     */
    public static void register() {
        // Loading this class already did everything
    }

    @NotNull
    public static List<Placeholder> getAll() {
        return PLACEHOLDERS;
    }

}
