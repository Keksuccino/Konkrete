package de.keksuccino.persephone.file;

import org.jetbrains.annotations.NotNull;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * Remembers for a few seconds what {@link FileOpener} opened, so {@link PathProtection} can keep it from changing.
 *
 * <p>The system opens paths in the background, after the checks of the opener are done. Without this, someone could let the game open a harmless directory and replace it right after that
 * with a dangerous file of the same name, and the system would open that one instead.</p>
 */
final class RecentlyOpenedPaths {

    static final RecentlyOpenedPaths INSTANCE = new RecentlyOpenedPaths(System::nanoTime);
    static final long LOCK_NANOS = TimeUnit.SECONDS.toNanos(10L);

    private final LongSupplier nanoTime;
    /** Guarded by itself. */
    private final List<OpenedPath> openedPaths = new ArrayList<>();

    RecentlyOpenedPaths(@NotNull LongSupplier nanoTime) {
        this.nanoTime = nanoTime;
    }

    /**
     * @param realPath The path that gets opened, with all links resolved.
     */
    void add(@NotNull Path realPath) {
        synchronized (this.openedPaths) {
            this.removeExpired();
            this.openedPaths.add(new OpenedPath(realPath, this.nanoTime.getAsLong()));
        }
    }

    /**
     * @param realPath A path with all links resolved.
     * @return If the path itself, or something inside of it, got opened just now.
     */
    boolean containsAtOrBelow(@NotNull Path realPath) {
        synchronized (this.openedPaths) {
            this.removeExpired();
            for (OpenedPath openedPath : this.openedPaths) {
                if (openedPath.realPath().startsWith(realPath)) return true;
            }
            return false;
        }
    }

    private void removeExpired() {
        long now = this.nanoTime.getAsLong();
        this.openedPaths.removeIf(openedPath -> (now - openedPath.openedNanos()) >= LOCK_NANOS);
    }

    private record OpenedPath(@NotNull Path realPath, long openedNanos) {
    }

}
