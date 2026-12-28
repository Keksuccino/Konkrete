package de.keksuccino.persephone.placeholder.placeholders.server;

import de.keksuccino.persephone.level.ServerInfo;
import de.keksuccino.persephone.placeholder.PlaceholderRegistry;
import org.jetbrains.annotations.NotNull;

/**
 * All placeholders about servers that the player doesn't have to be on, like in the server list. Only for the client.
 */
public final class ServerPlaceholders {

    private ServerPlaceholders() {
    }

    public static void registerAll() {
        PlaceholderRegistry.register(new ServerInfoPlaceholder("serverping", info -> String.valueOf(info.pingMillis())));
        PlaceholderRegistry.register(new ServerInfoPlaceholder("serverstatus", ServerPlaceholders::getStatus));
        PlaceholderRegistry.register(new ServerInfoPlaceholder("serverversion", ServerPlaceholders::getVersion));
        PlaceholderRegistry.register(new ServerInfoPlaceholder("serverplayercount", ServerPlaceholders::getPlayerCount));
        PlaceholderRegistry.register(new ServerMotdPlaceholder());
    }

    /**
     * Not localized, because texts of users compare it with these words. Some servers send their infos, but never answer the ping, so a missing ping doesn't mean that the server is offline.
     */
    @NotNull
    static String getStatus(@NotNull ServerInfo info) {
        return info.isOnline() ? "§aOnline" : "§cOffline";
    }

    /**
     * Empty as long as the version is unknown, for example because the server is offline.
     */
    @NotNull
    static String getVersion(@NotNull ServerInfo info) {
        return (info.version() != null) ? info.version().getString() : "";
    }

    @NotNull
    static String getPlayerCount(@NotNull ServerInfo info) {
        return (info.playerCount() != null) ? info.playerCount().getString() : "0/0";
    }

}
