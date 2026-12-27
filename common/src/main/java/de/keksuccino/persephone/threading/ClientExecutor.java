package de.keksuccino.persephone.threading;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import java.util.Objects;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;

/**
 * Runs tasks in the main thread of the client, for example to continue there after something finished in the background:
 *
 * <pre>{@code
 * WebRequest.get(url).fetchAsync(WebResponse::readText).thenAcceptAsync(this::showText, ClientExecutor.INSTANCE);
 * }</pre>
 *
 * <p>Better for this than {@code Minecraft.getInstance()}, which forgets all of its waiting tasks when the player leaves a world. It also runs all of them at once, so too many tasks freeze the game.
 * This one only uses a few milliseconds per frame, and keeps the rest for the next frames. Tasks always run in the order they came in, and never right away, even if they come from the main thread.</p>
 */
public final class ClientExecutor implements Executor {

    public static final ClientExecutor INSTANCE = new ClientExecutor();

    private static final Logger LOGGER = LogManager.getLogger();
    private static final long MAX_NANOS_PER_FRAME = TimeUnit.MILLISECONDS.toNanos(4L);

    private final ConcurrentLinkedQueue<Runnable> tasks = new ConcurrentLinkedQueue<>();

    ClientExecutor() {
    }

    @Override
    public void execute(@NotNull Runnable task) {
        this.tasks.add(Objects.requireNonNull(task));
    }

    /**
     * Gets called by the game at the start of every frame. Runs at least one task, so slow ones can't stop all other ones.
     */
    public void runTasks() {
        Runnable task = this.tasks.poll();
        if (task == null) return;
        long startNanos = System.nanoTime();
        do {
            try {
                task.run();
            } catch (Exception ex) {
                LOGGER.error("[PERSEPHONE] A task in the main thread failed!", ex);
            }
        } while (((System.nanoTime() - startNanos) < MAX_NANOS_PER_FRAME) && ((task = this.tasks.poll()) != null));
    }

}
