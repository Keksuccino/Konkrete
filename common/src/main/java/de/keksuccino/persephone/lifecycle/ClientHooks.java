package de.keksuccino.persephone.lifecycle;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/**
 * The moments in the life of the client that code can hook into. All listeners run in the main thread. On dedicated servers, they never run.
 *
 * <pre>{@code
 * ClientHook.Listener listener = ClientHooks.TICK_END.register(this::tick);
 * // Later, when it's not needed anymore
 * listener.remove();
 * }</pre>
 */
public final class ClientHooks {

    /** Before the game ticks, 20 times per second. Also runs in menus and while the game is paused. */
    public static final ClientHook TICK_START = new ClientHook("tick start");
    /** After the game ticked. */
    public static final ClientHook TICK_END = new ClientHook("tick end");
    /** At the very start of a frame, before screens and the HUD collect what they want to render. */
    public static final ClientHook FRAME_START = new ClientHook("frame start");
    /** After screens and the HUD collected what they want to render, right before the GPU starts to render it. */
    public static final ClientHook RENDER_START = new ClientHook("render start");
    /** When Minecraft starts to load its resources, also for the first time while the game starts. */
    public static final ClientHook RELOAD_START = new ClientHook("resource reload start");
    /** When Minecraft successfully loaded its resources. Doesn't run for reloads that failed. */
    public static final ClientHook RELOAD_FINISH = new ClientHook("resource reload finish");

    private static final ClientHook SHUTDOWN = new ClientHook("shutdown");
    private static volatile boolean shuttingDown;

    private ClientHooks() {
    }

    /**
     * Runs the action once when the game closes, while the window, the GPU device and the sound engine still exist, so it's the right moment to free things that depend on them. It runs in the main
     * thread, and the game waits for it, so it should be fast.
     *
     * <p><b>It doesn't run if the game crashes or gets killed.</b> So save important data when it changes, and not only in here. It also never runs on dedicated servers.</p>
     *
     * <p>The newest action runs first, because it can depend on things that got set up before it. Actions that get registered after the game started to close run right away, in the thread that
     * registers them.</p>
     *
     * @return Call {@link ClientHook.Listener#remove()} on it if the thing gets freed earlier. Otherwise, the action and everything it uses stays in memory until the game closes.
     */
    @NotNull
    public static ClientHook.Listener onShutdown(@NotNull Runnable action) {
        ClientHook.Listener listener = SHUTDOWN.register(action);
        // Only this one, because the others have to run in the main thread, and this can be any thread
        if (shuttingDown) SHUTDOWN.runLastTime(listener);
        return listener;
    }

    /**
     * True as soon as the game started to close. From then on, nothing should start new background work anymore.
     */
    public static boolean isShuttingDown() {
        return shuttingDown;
    }

    /**
     * Gets called by the game, never call this yourself.
     */
    @ApiStatus.Internal
    public static void runShutdown() {
        shuttingDown = true;
        SHUTDOWN.runLastTime();
    }

}
