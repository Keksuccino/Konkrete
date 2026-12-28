package de.keksuccino.persephone.level;

import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;

/**
 * What a server tells about itself in the server list, see {@link ServerStatusCache}.
 *
 * @param motd The description of the server, which can have multiple lines. Tells what's wrong if the server isn't online.
 * @param version The name of the Minecraft version, which can also be any other text. NULL if the server isn't online.
 * @param protocol The number of the network protocol, which the client can compare with its own one. 0 if unknown.
 * @param playerCount The players as text, like {@code 5/20}. NULL if the server isn't online.
 * @param onlinePlayers -1 if unknown.
 * @param maxPlayers -1 if unknown.
 * @param playerNames Some of the players, like the server list shows them when hovering over the player count.
 * @param pingMillis -1 if the server isn't online, or if it only sent its status, but didn't answer the ping.
 * @param icon The icon as PNG file with up to 1024x1024 pixels, or NULL if there is none. Never change the array.
 */
public record ServerInfo(@NotNull State state, @NotNull Component motd, @Nullable Component version, int protocol, @Nullable Component playerCount, int onlinePlayers, int maxPlayers, @NotNull List<Component> playerNames, long pingMillis, byte @Nullable [] icon) {

    static final ServerInfo PINGING = withoutStatus(State.PINGING, Component.translatable("multiplayer.status.pinging"));

    @NotNull
    static ServerInfo withoutStatus(@NotNull State state, @NotNull Component motd) {
        return new ServerInfo(state, motd, null, 0, null, -1, -1, List.of(), -1L, null);
    }

    public boolean isOnline() {
        return this.state == State.ONLINE;
    }

    public enum State {

        /** The server got asked for the first time and didn't answer yet. */
        PINGING,
        ONLINE,
        /** The server didn't answer, or it doesn't exist. */
        OFFLINE

    }

}
