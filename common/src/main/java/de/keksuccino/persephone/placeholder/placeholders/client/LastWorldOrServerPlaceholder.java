package de.keksuccino.persephone.placeholder.placeholders.client;

import de.keksuccino.persephone.level.LastLevel;
import de.keksuccino.persephone.level.LastLevelTracker;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderCategory;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import org.jetbrains.annotations.NotNull;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * The path or name of the local world the player joined last, or the address of the server.
 */
public final class LastWorldOrServerPlaceholder extends BuiltInPlaceholder {

    private static final String TYPE = "type";
    private static final String FULL_WORLD_PATH = "full_world_path";

    private final Supplier<LastLevel> lastLevel;

    public LastWorldOrServerPlaceholder() {
        this(LastLevelTracker::get);
    }

    LastWorldOrServerPlaceholder(@NotNull Supplier<LastLevel> lastLevel) {
        super("last_world_server", PlaceholderCategory.CLIENT, TYPE, "both", FULL_WORLD_PATH, "true");
        this.lastLevel = Objects.requireNonNull(lastLevel);
    }

    @Override
    @NotNull
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        LastLevel level = this.lastLevel.get();
        if (level == null) return "";
        String type = dps.getString(TYPE, "");
        if (!type.equals("both") && !type.equals(level.isServer() ? "server" : "world")) return "";
        if (level.isServer()) return withPort(level.location());
        return dps.getBoolean(FULL_WORLD_PATH, true) ? level.location() : level.shortLocation();
    }

    /**
     * Players mostly enter addresses without a port, but this always returned one, and texts of users can depend on that.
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
