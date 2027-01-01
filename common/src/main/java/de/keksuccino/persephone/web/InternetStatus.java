package de.keksuccino.persephone.web;

import de.keksuccino.persephone.threading.BackgroundTask;
import de.keksuccino.persephone.threading.ClientExecutor;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Knows if there is an internet connection. Checks it in the background, but only as long as someone needs it.
 *
 * <p>This only is good for showing the status to the user or for skipping something early. Even with an internet connection, every single server can still be offline, so requests always need to handle failures.</p>
 */
public final class InternetStatus {

    private static final Logger LOGGER = LogManager.getLogger();

    /**
     * Pages that exist for exactly this, plus one that is important for Minecraft. Not every server is available in every country, so one of them is enough. All of them have to be encrypted,
     * because login pages of public networks can answer in the name of other servers, but can't fake their certificate.
     */
    private static final List<String> CHECK_URLS = List.of("https://cp.cloudflare.com/generate_204", "https://www.gstatic.com/generate_204", "https://captive.apple.com/hotspot-detect.html", "https://api.minecraftservices.com/");
    private static final Duration CHECK_TIMEOUT = Duration.ofSeconds(3L);
    private static final Duration CHECK_INTERVAL = Duration.ofSeconds(20L);
    /** Checking stops after nobody asked for the status for this long. */
    private static final Duration IDLE_TIME = Duration.ofMinutes(2L);

    private static volatile int preferredUrl = 0;
    private static final InternetStatus INSTANCE = new InternetStatus(InternetStatus::checkConnection, CHECK_INTERVAL, IDLE_TIME);

    private final BooleanSupplier connectionCheck;
    private final long intervalNanos;
    private final long idleNanos;
    private final ReentrantLock lock = new ReentrantLock();
    private final Condition checkRequested = this.lock.newCondition();
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    /** Gets completed by the next check that starts from now on, or NULL if nobody waits for one. */
    @Nullable
    private CompletableFuture<Boolean> nextResult;
    private volatile boolean running = false;
    /** NULL until the first check is done. */
    @Nullable
    private volatile Boolean available;
    private volatile long lastUsedNanos;

    InternetStatus(@NotNull BooleanSupplier connectionCheck, @NotNull Duration interval, @NotNull Duration idleTime) {
        this.connectionCheck = connectionCheck;
        this.intervalNanos = interval.toNanos();
        this.idleNanos = idleTime.toNanos();
    }

    // ---------------------------------------- Shared instance ----------------------------------------

    /**
     * Tells if there is an internet connection. Never blocks, so it is safe in the main thread and in every frame. The first call starts checking the connection every 20 seconds, which stops when
     * nobody asks for it anymore.
     *
     * @return The result of the last check. Also FALSE as long as nobody knows the status, see {@link #isKnown()}. Use {@link #check()} to wait for a new result.
     */
    public static boolean isAvailable() {
        return INSTANCE.getStatus();
    }

    /**
     * Tells if {@link #isAvailable()} already knows the status. Ask this before showing something like a warning that there is no connection. Never blocks, and also starts checking the connection.
     *
     * @return FALSE until the first check is done. That starts from the beginning if nobody asked for the status for some minutes.
     */
    public static boolean isKnown() {
        return INSTANCE.hasStatus();
    }

    /**
     * Starts a new check of the connection in the background and returns right away.
     *
     * @return TRUE if there is a connection. Never fails. Without a connection, it can take some seconds until the result is there. It arrives in a background thread, so use methods like
     * {@code thenAcceptAsync} with {@link ClientExecutor#INSTANCE} to continue in the main thread.
     */
    @NotNull
    public static CompletableFuture<Boolean> check() {
        return INSTANCE.requestCheck();
    }

    /**
     * Keeps checking the connection every 20 seconds until the listener gets removed.
     *
     * @param executor Runs the listener. Use {@link ClientExecutor} to run it in the main thread, or {@code Runnable::run} for the background thread.
     * @param listener Gets TRUE if there is a connection. Gets called once with the current status, and then every time it changes.
     */
    public static void addListener(@NotNull Executor executor, @NotNull Consumer<Boolean> listener) {
        INSTANCE.add(executor, listener);
    }

    /**
     * @param listener Has to be the exact same object. Writing {@code this::method} again creates a new one, so keep the listener in a field.
     */
    public static void removeListener(@NotNull Consumer<Boolean> listener) {
        INSTANCE.remove(listener);
    }

    private static boolean checkConnection() {
        int firstUrl = preferredUrl;
        for (int i = 0; i < CHECK_URLS.size(); i++) {
            int index = (firstUrl + i) % CHECK_URLS.size();
            WebLimits limits = new WebLimits(CHECK_TIMEOUT, CHECK_TIMEOUT, CHECK_TIMEOUT, 0L);
            try (WebResponse ignored = WebRequest.head(CHECK_URLS.get(index)).limits(limits).retry(WebRetry.NONE).followRedirects(false).send()) {
                // Doesn't matter what it answered. The next check starts with the same one, so there is only one request most of the time.
                preferredUrl = index;
                return true;
            } catch (IOException ex) {
                LOGGER.debug("[PERSEPHONE] Internet check failed: {}", CHECK_URLS.get(index), ex);
                if (WebOperation.isShutDown() || Thread.currentThread().isInterrupted()) return false;
            }
        }
        return false;
    }

    // ---------------------------------------- Checking ----------------------------------------

    boolean getStatus() {
        this.use();
        Boolean status = this.available;
        return (status != null) && status;
    }

    boolean hasStatus() {
        this.use();
        return this.available != null;
    }

    private void use() {
        this.lastUsedNanos = System.nanoTime();
        // If checking stops at exactly this moment, the next call starts it again
        if (this.running) return;
        this.lock.lock();
        try {
            this.start();
        } finally {
            this.lock.unlock();
        }
    }

    @NotNull
    CompletableFuture<Boolean> requestCheck() {
        this.lastUsedNanos = System.nanoTime();
        this.lock.lock();
        try {
            if (this.nextResult == null) this.nextResult = new CompletableFuture<>();
            // Never changes afterwards, even if the check is done before this method is
            CompletableFuture<Boolean> result = this.nextResult.copy();
            this.start();
            this.checkRequested.signalAll();
            return result;
        } finally {
            this.lock.unlock();
        }
    }

    void add(@NotNull Executor executor, @NotNull Consumer<Boolean> listener) {
        this.listeners.add(new Listener(executor, listener));
        // Checking again right away also tells the new listener about the current status
        this.requestCheck();
    }

    void remove(@NotNull Consumer<Boolean> listener) {
        this.listeners.removeIf(existing -> existing.listener == listener);
    }

    boolean isRunning() {
        return this.running;
    }

    /**
     * Has to get called while holding the lock.
     */
    private void start() {
        if (this.running) return;
        this.running = true;
        BackgroundTask.start("Persephone-InternetStatus", () -> {
            this.run();
            return null;
        });
    }

    private void run() {
        boolean firstCheck = true;
        while (true) {
            CompletableFuture<Boolean> result;
            this.lock.lock();
            try {
                if (!this.waitForNextCheck(firstCheck)) {
                    // Nothing keeps it up to date from now on
                    this.available = null;
                    this.running = false;
                    return;
                }
                // Everyone who asks for a check from now on needs a new one, because this one could be in the middle of finding no connection
                result = (this.nextResult != null) ? this.nextResult : new CompletableFuture<>();
                this.nextResult = null;
            } finally {
                this.lock.unlock();
            }
            firstCheck = false;
            boolean status = this.checkSafely();
            // Closing the game stops all checks, so the result would be wrong
            if (!WebOperation.isShutDown()) this.publish(status);
            // Runs the code that waits for it in another thread, so it can't block this one
            result.completeAsync(() -> status);
        }
    }

    /**
     * @return FALSE if nobody needs the status anymore.
     */
    private boolean waitForNextCheck(boolean firstCheck) {
        long remaining = firstCheck ? 0L : this.intervalNanos;
        while ((remaining > 0L) && (this.nextResult == null)) {
            try {
                remaining = this.checkRequested.awaitNanos(remaining);
            } catch (InterruptedException ex) {
                return false;
            }
        }
        return (this.nextResult != null) || !this.listeners.isEmpty() || ((System.nanoTime() - this.lastUsedNanos) < this.idleNanos);
    }

    private boolean checkSafely() {
        try {
            return this.connectionCheck.getAsBoolean();
        } catch (Throwable ex) {
            LOGGER.error("[PERSEPHONE] Failed to check the internet connection!", ex);
            return false;
        }
    }

    private void publish(boolean status) {
        this.available = status;
        this.listeners.forEach(listener -> listener.notify(status));
    }

    private static final class Listener {

        private final Executor executor;
        private final Consumer<Boolean> listener;
        /** Only gets used by the thread that checks the connection. */
        @Nullable
        private Boolean lastStatus;

        private Listener(@NotNull Executor executor, @NotNull Consumer<Boolean> listener) {
            this.executor = executor;
            this.listener = listener;
        }

        private void notify(boolean status) {
            if ((this.lastStatus != null) && (this.lastStatus == status)) return;
            this.lastStatus = status;
            try {
                this.executor.execute(() -> this.listener.accept(status));
            } catch (Throwable ex) {
                // Also catches errors, like the ones of mods that aren't compatible, because they would stop the status for all other mods
                LOGGER.error("[PERSEPHONE] A listener for the internet connection failed!", ex);
            }
        }

    }

}
