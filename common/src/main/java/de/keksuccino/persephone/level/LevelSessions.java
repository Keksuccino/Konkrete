package de.keksuccino.persephone.level;

import de.keksuccino.persephone.lifecycle.ClientHook;
import de.keksuccino.persephone.lifecycle.ClientHooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.server.IntegratedServer;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.net.SocketAddress;
import java.nio.file.Path;

/**
 * Tells which local world or server the player is on, and when that changes. Only works in the main thread of the client, except for {@link #isSingleplayer()} and {@link #isMultiplayer()}.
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

    @Nullable
    private static String getAddress(@NotNull ClientPacketListener connection, @Nullable ServerData serverData) {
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
        boolean loading = minecraft.gui.screen() instanceof LevelLoadingScreen;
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
