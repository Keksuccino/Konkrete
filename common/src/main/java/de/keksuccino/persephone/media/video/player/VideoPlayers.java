package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.lifecycle.ClientHooks;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.NotNull;
import java.lang.ref.WeakReference;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Knows all open video players. It updates the textures of the visible ones before the game renders a frame, because nothing may get uploaded while the level or the GUI already
 * gets rendered. And it closes all of them before the game destroys its window.<br>
 * Mods only need this class to measure how much time the videos take.
 */
public final class VideoPlayers {

    /** Weak references, so forgotten players can still get garbage collected. */
    private static final List<WeakReference<VideoPlayer>> PLAYERS = new CopyOnWriteArrayList<>();
    /** When {@link #update()} got called the last time, and how long it took. Only used by the render thread. */
    private static long updateStartNanos;
    private static long updateDurationNanos;

    static {
        ClientHooks.RENDER_START.register(VideoPlayers::update);
        ClientHooks.onShutdown(VideoPlayers::closeAll);
    }

    private VideoPlayers() {
    }

    static void add(@NotNull VideoPlayer player) {
        PLAYERS.add(new WeakReference<>(player));
        // Closing all players could have missed this one
        if (ClientHooks.isShuttingDown()) player.close();
    }

    private static void update() {
        if (PLAYERS.isEmpty()) return;
        updateStartNanos = System.nanoTime();
        boolean gamePaused = Minecraft.getInstance().isPaused();
        for (WeakReference<VideoPlayer> reference : PLAYERS) {
            VideoPlayer player = reference.get();
            if ((player == null) || player.isClosed()) {
                PLAYERS.remove(reference);
            } else {
                player.update(gamePaused);
            }
        }
        updateDurationNanos = System.nanoTime() - updateStartNanos;
    }

    /**
     * When the last update of all videos together started, as {@link System#nanoTime()}, or 0 if there was none yet. Updates only happen in frames in which there is a player, so this tells if
     * {@link #getUpdateDurationNanos()} belongs to the current frame or is an old value. Only for the render thread.
     */
    public static long getUpdateStartNanos() {
        return updateStartNanos;
    }

    /**
     * How many nanoseconds the render thread needed for the last update of all videos together, or 0 if there was none yet. Keeps its old value while there are no players, see
     * {@link #getUpdateStartNanos()}. Only for the render thread.
     */
    public static long getUpdateDurationNanos() {
        return updateDurationNanos;
    }

    private static void closeAll() {
        for (WeakReference<VideoPlayer> reference : PLAYERS) {
            VideoPlayer player = reference.get();
            if (player != null) player.close();
        }
        PLAYERS.clear();
        VideoTexture.closeAllNow();
        SubtitleTexture.closeAllNow();
    }

}
