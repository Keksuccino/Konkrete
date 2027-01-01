package de.keksuccino.persephone.threading;

import de.keksuccino.persephone.platform.Services;
import net.minecraft.client.Minecraft;
import net.minecraft.server.MinecraftServer;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.function.BooleanSupplier;

/**
 * Finds out if the current thread is the main thread, in code that runs on the client and on dedicated servers. That's the render thread of the client, or the server thread of a dedicated server.
 *
 * <p><b>The server of a singleplayer world has its own thread, which is not the main thread.</b> Code that works with the world of a server needs
 * {@link MinecraftServer#isSameThread()} instead.</p>
 */
public final class MainThread {

    @Nullable
    private static volatile Side side;

    private MainThread() {
    }

    /**
     * If this is the client. Only FALSE on dedicated servers, so the server of a singleplayer world counts as the client too.
     */
    public static boolean isClient() {
        return getSide().client();
    }

    /**
     * If the current thread is the main thread.
     */
    public static boolean isCurrent() {
        return getSide().mainThreadCheck().getAsBoolean();
    }

    @NotNull
    private static Side getSide() {
        Side current = side;
        if (current == null) {
            boolean client = Services.PLATFORM.isOnClient();
            // Only the client is allowed to load the class with the client check
            current = new Side(client, client ? ClientCheck.INSTANCE : MainThread::isServerThread);
            side = current;
        }
        return current;
    }

    /**
     * For code that runs without a game, like tests. NULL detects the side again.
     */
    @ApiStatus.Internal
    public static void setSide(@Nullable Side newSide) {
        side = newSide;
    }

    /**
     * A dedicated server only ever has one server thread, and it has the same name the whole time.
     */
    private static boolean isServerThread() {
        return MinecraftServer.SERVER_THREAD_NAME.equals(Thread.currentThread().getName());
    }

    @ApiStatus.Internal
    public record Side(boolean client, @NotNull BooleanSupplier mainThreadCheck) {
    }

    /**
     * Its own class, so dedicated servers never load {@link Minecraft}.
     */
    private static final class ClientCheck implements BooleanSupplier {

        private static final BooleanSupplier INSTANCE = new ClientCheck();

        @Override
        public boolean getAsBoolean() {
            return Minecraft.getInstance().isSameThread();
        }

    }

}
