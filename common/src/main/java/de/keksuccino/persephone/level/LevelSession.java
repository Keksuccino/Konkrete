package de.keksuccino.persephone.level;

import net.minecraft.world.level.storage.LevelResource;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.file.Path;

/**
 * The time a player spends in a local world or on a server, see {@link LevelSessions}. Changing the dimension doesn't start a new one.
 *
 * @param name The name of the world, or the name of the server in the server list. If the server has no name, it's the address, or an empty text if that's unknown too.
 * @param directory The absolute path of the world folder. NULL for servers.
 * @param address The address of the server, normally like the player entered it. If another server transferred the player, it's the address of the new one, but the name still is the one of the first server. If the game doesn't know the
 *                address, it's the one of the network connection, like {@code mc.example.com/203.0.113.5:25565} or only the IP and the port. So the same server can have different addresses. NULL for local worlds, and if there is no
 *                address at all.
 * @param newWorld If the local world got created right before joining it. Always FALSE for servers.
 */
public record LevelSession(@NotNull String name, @Nullable Path directory, @Nullable String address, boolean newWorld) {

    /**
     * Also TRUE if the world is open for other players.
     */
    public boolean isLocal() {
        return this.directory != null;
    }

    /**
     * @return The absolute path of the icon of the local world, which doesn't have to exist. NULL for servers.
     */
    @Nullable
    public Path iconFile() {
        return (this.directory != null) ? this.directory.resolve(LevelResource.ICON_FILE.id()) : null;
    }

}
