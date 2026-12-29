package de.keksuccino.persephone.placeholder.placeholders.client;

import de.keksuccino.persephone.level.LastLevel;
import de.keksuccino.persephone.level.LastLevelTracker;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderAvailability;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import de.keksuccino.persephone.registry.Category;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import org.jetbrains.annotations.NotNull;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * The path or name of the local world the player joined last, or the address of the server.
 */
public final class LastWorldOrServerPlaceholder extends BuiltInPlaceholder {

    private static final Parameter TYPE = Parameter.builder("type", ParameterType.CHOICE).options("both", "server", "world").defaultValue("both").build();
    private static final Parameter FULL_WORLD_PATH = Parameter.builder("full_world_path", ParameterType.BOOLEAN).defaultValue("true").optional().onlyWhen("type", "both", "world").build();

    private final Supplier<LastLevel> lastLevel;

    public LastWorldOrServerPlaceholder() {
        this(LastLevelTracker::get);
    }

    LastWorldOrServerPlaceholder(@NotNull Supplier<LastLevel> lastLevel) {
        super("last_world_server", Category.WORLD, PlaceholderAvailability.EVERYWHERE, TYPE, FULL_WORLD_PATH);
        this.lastLevel = Objects.requireNonNull(lastLevel);
    }

    @Override
    @NotNull
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        LastLevel level = this.lastLevel.get();
        if (level == null) return "";
        String type = dps.tryGetChoice(TYPE);
        if (!"both".equals(type) && !(level.isServer() ? "server" : "world").equals(type)) return "";
        if (level.isServer()) return withPort(level.location());
        return dps.getBoolean(FULL_WORLD_PATH) ? level.location() : level.shortLocation();
    }

    /**
     * Players mostly enter addresses without a port, so this adds the default one. That way, the result is the same for the same server, no matter how the player wrote its address.
     */
    @NotNull
    private static String withPort(@NotNull String address) {
        ServerAddress parsed = ServerAddress.parseString(address);
        return parsed.getHost() + ":" + parsed.getPort();
    }

    @Override
    public boolean canRunAsync() {
        return false;
    }

    @Override
    public boolean isClientOnly() {
        return true;
    }

}
