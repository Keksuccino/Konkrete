package de.keksuccino.persephone.placeholder.placeholders.world;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterLookups;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.placeholders.remote.GameruleQuery;
import de.keksuccino.persephone.placeholder.placeholders.remote.ServerValueCache;
import de.keksuccino.persephone.placeholder.placeholders.remote.ServerValueRequests;
import de.keksuccino.persephone.placeholder.placeholders.remote.ServerValueSource;
import de.keksuccino.persephone.registry.Category;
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

    private static final Parameter NAME = Parameter.builder("name", ParameterType.LOOKUP).lookup(ParameterLookups.GAME_RULES).defaultValue("advance_time").build();
    private static final ServerValueCache<GameruleQuery> SERVER_VALUES = new ServerValueCache<>(ServerValueRequests.GAMERULES);

    public GameruleValuePlaceholder() {
        super("gamerule_value", Category.WORLD, "", NAME);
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
