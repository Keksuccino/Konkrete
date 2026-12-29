package de.keksuccino.persephone.placeholder.placeholders.server;

import de.keksuccino.persephone.level.ServerInfo;
import de.keksuccino.persephone.level.ServerStatusCache;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderAvailability;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.SharedParameters;
import de.keksuccino.persephone.registry.Category;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.function.Function;

/**
 * Something that a server tells about itself. The server with the address of the parameter {@code ip} gets pinged in the background.
 */
public final class ServerInfoPlaceholder extends BuiltInPlaceholder {

    private final Function<ServerInfo, String> value;

    public ServerInfoPlaceholder(@NotNull String id, @NotNull Function<ServerInfo, String> value) {
        super(id, Category.SERVER, PlaceholderAvailability.EVERYWHERE, SharedParameters.SERVER);
        this.value = Objects.requireNonNull(value);
    }

    /**
     * @return NULL without an address, so the text shows that something is wrong with the placeholder.
     */
    @Override
    @Nullable
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        String address = dps.getValue(SharedParameters.SERVER);
        return (address != null) ? this.value.apply(ServerStatusCache.get(address)) : null;
    }

    @Override
    public boolean isClientOnly() {
        return true;
    }

}
