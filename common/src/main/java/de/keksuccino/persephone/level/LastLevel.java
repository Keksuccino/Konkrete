package de.keksuccino.persephone.level;

import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import org.jetbrains.annotations.NotNull;
import java.nio.file.Path;

/**
 * The local world or server that the player joined last, see {@link LastLevelTracker}.
 *
 * @param isServer If it was a server and not a local world.
 * @param location The address of the server like the player entered it, or the absolute path of the world folder, always with {@code /} as separator. The world can be gone in the meantime.
 */
public record LastLevel(boolean isServer, @NotNull String location) {

    @NotNull
    public static LastLevel local(@NotNull Path directory) {
        return new LastLevel(false, directory.toAbsolutePath().normalize().toString().replace('\\', '/'));
    }

    @NotNull
    public static LastLevel server(@NotNull ServerData data, @NotNull ServerAddress address) {
        boolean hasAddress = (data.ip != null) && !data.ip.isBlank();
        return new LastLevel(true, hasAddress ? data.ip : (address.getHost() + ":" + address.getPort()));
    }

    /**
     * @return The address of the server, or the name of the world folder, which Minecraft calls level ID.
     */
    @NotNull
    public String shortLocation() {
        return this.isServer ? this.location : this.location.substring(this.location.lastIndexOf('/') + 1);
    }

}
