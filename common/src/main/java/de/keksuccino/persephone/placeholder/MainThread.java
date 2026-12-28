package de.keksuccino.persephone.placeholder;

import de.keksuccino.persephone.platform.Services;
import net.minecraft.client.Minecraft;
import net.minecraft.server.MinecraftServer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.function.BooleanSupplier;

/**
 * Finds out if the current thread is the main thread: the render thread of the client, or the server thread of a dedicated server.
 * The server of a singleplayer world has its own thread, which is not the main thread, because placeholders read things of the client there.
 */
final class MainThread {

    @Nullable
    private static volatile Side side;

    private MainThread() {
    }

    static boolean isClient() {
        return getSide().client();
    }

    static boolean isCurrent() {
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
    static void setSide(@Nullable Side newSide) {
        side = newSide;
    }

    /**
     * A dedicated server only ever has one server thread, and it has the same name the whole time.
     */
    private static boolean isServerThread() {
        return MinecraftServer.SERVER_THREAD_NAME.equals(Thread.currentThread().getName());
    }

    record Side(boolean client, @NotNull BooleanSupplier mainThreadCheck) {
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
