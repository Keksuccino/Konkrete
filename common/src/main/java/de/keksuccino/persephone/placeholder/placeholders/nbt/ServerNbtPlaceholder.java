package de.keksuccino.persephone.placeholder.placeholders.nbt;

import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderCategory;
import de.keksuccino.persephone.placeholder.placeholders.remote.ServerValueCache;
import de.keksuccino.persephone.placeholder.placeholders.remote.ServerValueRequests;
import de.keksuccino.persephone.placeholder.placeholders.remote.ServerValueSource;
import de.keksuccino.persephone.placeholder.placeholders.world.WorldPlaceholder;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import org.jetbrains.annotations.NotNull;

/**
 * NBT data of an entity, a block or a command storage, read by the server. Needs Persephone on the server, and values arrive a moment later. See {@link ServerNbtReader} for who can read what.
 */
public final class ServerNbtPlaceholder extends WorldPlaceholder {

    private static final ServerValueCache<NbtQuery> SERVER_VALUES = new ServerValueCache<>(ServerValueRequests.NBT);

    public ServerNbtPlaceholder() {
        super("nbt_data_get_server", PlaceholderCategory.ADVANCED, "", "source_type", "entity", "entity_selector", "@s", "block_pos", "", "storage_id", "minecraft:storage_key", "nbt_path", "foodLevel", "scale", "1.0", "return_type", "value");
    }

    /**
     * Adds another way to get the values, see {@link ServerValueCache#addFallbackSource(ServerValueSource)}.
     */
    public static void addFallbackSource(@NotNull ServerValueSource<NbtQuery> source) {
        SERVER_VALUES.addFallbackSource(source);
    }

    @Override
    @NotNull
    protected String read(@NotNull DeserializedPlaceholderString dps, @NotNull LocalPlayer player, @NotNull ClientLevel level) {
        return SERVER_VALUES.get(dps, () -> NbtQuery.of(dps));
    }

}
