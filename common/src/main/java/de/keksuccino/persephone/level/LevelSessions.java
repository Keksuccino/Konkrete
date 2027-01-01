package de.keksuccino.persephone.level;

import de.keksuccino.persephone.lifecycle.ClientHook;
import de.keksuccino.persephone.lifecycle.ClientHooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.server.IntegratedServer;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.net.SocketAddress;
import java.nio.file.Path;

/**
 * Tells which local world or server the player is on, and when that changes. Only works in the main thread of the client, except for {@link #isSingleplayer()}, {@link #isMultiplayer()} and
 * {@link #getServerAddress()}.
 *
 * <pre>{@code
 * LevelSessions.ENTERED.register(session -> {
 *     if (session.isLocal()) LOGGER.info("Playing in {}", session.directory());
 * });
 * }</pre>
 *
 * <p>If a server sends the player to another one behind the same address, like proxies do, that also counts as leaving and joining. Listeners that get registered while the player already is in a world
 * don't get told about joining it.</p>
 */
public final class LevelSessions {

    /** The world and the player exist, but the loading screen can still be open. Never runs if joining fails. */
    public static final LevelHook<LevelSession> JOINED = new LevelHook<>("level joined", LevelSessions::startTracking);
    /** The loading screen closed, so the player sees the world. Always runs after {@link #JOINED}, and never if the player leaves before that. */
    public static final LevelHook<LevelSession> ENTERED = new LevelHook<>("level entered", LevelSessions::startTracking);
    /** The player is about to leave. The world, the player and the integrated server still exist. */
    public static final LevelHook<LevelSession> LEAVING = new LevelHook<>("leaving level", LevelSessions::startTracking);

    @Nullable
    private static ClientHook.Listener tickListener;

    // Only get used in the main thread
    /** The world the integrated server runs, or the last one if it doesn't run. */
    @Nullable
    private static Path localDirectory;
    private static boolean newWorld = false;
    private static boolean trackingStarted = false;
    /** Where another server sent the player to, because Minecraft only keeps the data of the first one. NULL if the player joined the server on their own. */
    @Nullable
    private static volatile String transferAddress;
    @Nullable
    private static LevelSession session;
    /** Belongs to the session, and is a different one for every time the player joins. */
    @Nullable
    private static ClientPacketListener sessionConnection;
    private static boolean entered = false;

    private LevelSessions() {
    }

    /**
     * @return NULL if the player is in no world.
     */
    @Nullable
    public static LevelSession getCurrent() {
        Minecraft minecraft = Minecraft.getInstance();
        ClientPacketListener connection = minecraft.getConnection();
        if ((minecraft.level == null) || (connection == null)) return null;
        IntegratedServer server = minecraft.getSingleplayerServer();
        if (server != null) {
            // Not from the server, because its methods for paths are not safe to use outside of its own thread
            return new LevelSession(server.getWorldData().getLevelName(), localDirectory, null, newWorld);
        }
        ServerData serverData = connection.getServerData();
        String address = getAddress(connection, serverData);
        String name = ((serverData != null) && (serverData.name != null) && !serverData.name.isBlank()) ? serverData.name : address;
        return new LevelSession((name != null) ? name : "", null, address, false);
    }

    /**
     * @return If the player is in a local world that is not open for other players.
     */
    public static boolean isSingleplayer() {
        Minecraft minecraft = Minecraft.getInstance();
        IntegratedServer server = minecraft.getSingleplayerServer();
        return (minecraft.level != null) && (server != null) && !server.isPublished();
    }

    /**
     * @return If the player is on a server, or in a local world that is open for other players.
     */
    public static boolean isMultiplayer() {
        return (Minecraft.getInstance().level != null) && !isSingleplayer();
    }

    /**
     * Tells if the player already saw the world that they are in, also if that was before something listened to {@link #ENTERED}. In listeners of {@link #LEAVING}, this is about the world that the player leaves. Only works while one of the
     * hooks has a listener.
     */
    @ApiStatus.Internal
    public static boolean hasEntered() {
        return entered;
    }

    /**
     * @return The address of the server that the player is on, normally like they entered it, or NULL in local worlds and outside of worlds. {@link LevelSession#address()} explains it.
     */
    @Nullable
    public static String getServerAddress() {
        Minecraft minecraft = Minecraft.getInstance();
        // Not Minecraft#getConnection, because that one fails if the player leaves while another thread calls it
        LocalPlayer player = minecraft.player;
        // While the game leaves a world, the integrated server and the level are gone before the player
        if ((minecraft.level == null) || (player == null) || (minecraft.getSingleplayerServer() != null)) return null;
        return getAddress(player.connection, player.connection.getServerData());
    }

    @Nullable
    private static String getAddress(@NotNull ClientPacketListener connection, @Nullable ServerData serverData) {
        String newAddress = transferAddress;
        if (newAddress != null) return newAddress;
        if ((serverData != null) && (serverData.ip != null) && !serverData.ip.isBlank()) return serverData.ip;
        SocketAddress remoteAddress = connection.getConnection().getRemoteAddress();
        if (remoteAddress == null) return null;
        // Java writes resolved addresses as "host/ip:port", and leaves the host empty if it doesn't know it
        String address = remoteAddress.toString();
        return address.startsWith("/") ? address.substring(1) : address;
    }

    // ---------------------------------------- Tracking ----------------------------------------

    /**
     * Gets called by the game, never call this yourself.
     */
    @ApiStatus.Internal
    public static void onLocalWorldLoading(@NotNull Path directory, boolean isNewWorld) {
        localDirectory = directory.toAbsolutePath().normalize();
        newWorld = isNewWorld;
    }

    /**
     * Gets called by the game when it starts to connect to a server, never call this yourself.
     *
     * @param newTransferAddress The address if another server sent the player there, otherwise NULL.
     */
    @ApiStatus.Internal
    public static void onServerJoining(@Nullable String newTransferAddress) {
        transferAddress = newTransferAddress;
    }

    /**
     * Gets called by the game, never call this yourself.
     */
    @ApiStatus.Internal
    public static void onLeaving() {
        LevelSession left = session;
        if (left == null) return;
        session = null;
        sessionConnection = null;
        LEAVING.run(left);
    }

    private static synchronized void startTracking() {
        if (tickListener == null) tickListener = ClientHooks.TICK_START.register(LevelSessions::tick);
    }

    /**
     * @return FALSE if something still needs the tracking.
     */
    private static synchronized boolean stopTrackingIfUnused() {
        if (JOINED.hasListeners() || ENTERED.hasListeners() || LEAVING.hasListeners()) return false;
        if (tickListener != null) tickListener.remove();
        tickListener = null;
        return true;
    }

    private static void tick() {
        if (stopTrackingIfUnused()) {
            trackingStarted = false;
            session = null;
            sessionConnection = null;
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        ClientPacketListener connection = (minecraft.level != null) ? minecraft.getConnection() : null;
        // Another screen can cover the loading screen, for example a dialog of the server
        boolean loading = (connection == null) || !connection.hasClientLoaded() || (minecraft.gui.screen() instanceof LevelLoadingScreen);
        if (!trackingStarted) {
            trackingStarted = true;
            session = getCurrent();
            sessionConnection = connection;
            entered = !loading;
            return;
        }
        // Normally, the game already told about leaving before that
        if ((session != null) && (connection != sessionConnection)) onLeaving();
        if ((session == null) && (connection != null)) {
            session = getCurrent();
            sessionConnection = connection;
            entered = false;
            if (session != null) JOINED.run(session);
        }
        if ((session != null) && !entered && !loading) {
            entered = true;
            ENTERED.run(session);
        }
    }

}
