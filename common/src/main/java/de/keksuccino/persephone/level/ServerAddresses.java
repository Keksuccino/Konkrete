package de.keksuccino.persephone.level;

import com.google.common.net.HostAndPort;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Compares the addresses of servers, which people can write in many ways. Never asks the network, so the domain and the IP of the same server are different. Works in every thread.
 */
public final class ServerAddresses {

    /** The port of servers that have none in their address. */
    public static final int DEFAULT_PORT = 25565;

    private ServerAddresses() {
    }

    /**
     * Checks if the address of a server is the one that someone is looking for. Fast enough for every frame.
     *
     * <pre>{@code
     * ServerAddresses.matches("mc.example.com", "MC.Example.com:25570"); // true, because every port is fine
     * ServerAddresses.matches("mc.example.com:25565", "mc.example.com"); // true, because that's the default port
     * ServerAddresses.matches("mc.example.com:25570", "mc.example.com"); // false
     * }</pre>
     *
     * <p>Upper and lower case don't matter. The name in front of an {@code @} and everything after a {@code ?} get ignored, because they only are data for the server.</p>
     *
     * @param wanted The address to look for. Without a port, all ports of the server count.
     * @param address The real address of the server, like the player entered it.
     * @return FALSE if one of them isn't a valid address.
     */
    public static boolean matches(@NotNull String wanted, @NotNull String address) {
        HostAndPort wantedServer = parse(wanted);
        HostAndPort server = parse(address);
        if ((wantedServer == null) || (server == null) || !wantedServer.getHost().equalsIgnoreCase(server.getHost())) return false;
        return !wantedServer.hasPort() || (wantedServer.getPort() == server.getPortOrDefault(DEFAULT_PORT));
    }

    /**
     * Reads the same parts as {@link net.minecraft.client.multiplayer.resolver.ServerAddress}, but still knows if there was a port, and doesn't log something every time an address is invalid.
     *
     * @return NULL if the address is invalid or has no host.
     */
    @Nullable
    private static HostAndPort parse(@NotNull String address) {
        int dataStart = address.lastIndexOf('?');
        String server = (dataStart >= 0) ? address.substring(0, dataStart) : address;
        try {
            HostAndPort parsed = HostAndPort.fromString(server.substring(server.indexOf('@') + 1).strip());
            return !parsed.getHost().isEmpty() ? parsed : null;
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

}
