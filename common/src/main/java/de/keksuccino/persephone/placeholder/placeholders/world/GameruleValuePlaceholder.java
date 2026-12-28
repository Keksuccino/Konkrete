package de.keksuccino.persephone.placeholder.placeholders.world;

import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderCategory;
import de.keksuccino.persephone.placeholder.placeholders.remote.GameruleQuery;
import de.keksuccino.persephone.placeholder.placeholders.remote.ServerValueCache;
import de.keksuccino.persephone.placeholder.placeholders.remote.ServerValueRequests;
import de.keksuccino.persephone.placeholder.placeholders.remote.ServerValueSource;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.server.IntegratedServer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The value of a game rule, see {@link GameruleValues} for the supported names. Servers don't tell their game rules to clients, so they need Persephone too, and values arrive a moment later.
 */
public final class GameruleValuePlaceholder extends WorldPlaceholder {

    private static final String NAME = "name";
    private static final ServerValueCache<GameruleQuery> SERVER_VALUES = new ServerValueCache<>(ServerValueRequests.GAMERULES);

    public GameruleValuePlaceholder() {
        super("gamerule_value", PlaceholderCategory.WORLD, "", NAME, "advance_time");
    }

    /**
     * Adds another way to get the values, see {@link ServerValueCache#addFallbackSource(ServerValueSource)}.
     */
    public static void addFallbackSource(@NotNull ServerValueSource<GameruleQuery> source) {
        SERVER_VALUES.addFallbackSource(source);
    }

    @Override
    @Nullable
    protected String read(@NotNull DeserializedPlaceholderString dps, @NotNull LocalPlayer player, @NotNull ClientLevel level) {
        String name = GameruleValues.normalizeName(dps.getValue(NAME));
        if (name == null) return null;
        IntegratedServer server = Minecraft.getInstance().getSingleplayerServer();
        return (server != null) ? GameruleValues.getValue(server.getGameRules(), name) : SERVER_VALUES.get(dps, () -> new GameruleQuery(name));
    }

}
