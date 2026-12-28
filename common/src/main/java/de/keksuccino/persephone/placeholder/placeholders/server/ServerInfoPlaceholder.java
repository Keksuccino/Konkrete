package de.keksuccino.persephone.placeholder.placeholders.server;

import de.keksuccino.persephone.level.ServerInfo;
import de.keksuccino.persephone.level.ServerStatusCache;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderCategory;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.function.Function;

/**
 * Something that a server tells about itself. The server with the address of the value {@code ip} gets pinged in the background.
 */
public final class ServerInfoPlaceholder extends BuiltInPlaceholder {

    static final String ADDRESS = "ip";
    static final String EXAMPLE_ADDRESS = "someserver.com:25565";

    private final Function<ServerInfo, String> value;

    public ServerInfoPlaceholder(@NotNull String id, @NotNull Function<ServerInfo, String> value) {
        super(id, PlaceholderCategory.SERVER, ADDRESS, EXAMPLE_ADDRESS);
        this.value = Objects.requireNonNull(value);
    }

    /**
     * @return NULL without an address, so the text shows that something is wrong with the placeholder.
     */
    @Override
    @Nullable
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        String address = dps.getValue(ADDRESS);
        return (address != null) ? this.value.apply(ServerStatusCache.get(address)) : null;
    }

    @Override
    public boolean isClientOnly() {
        return true;
    }

}
