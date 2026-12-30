package de.keksuccino.persephone.file;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.nio.file.ClosedWatchServiceException;
import java.nio.file.FileStore;
import java.nio.file.FileSystem;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.nio.file.Watchable;
import java.nio.file.attribute.UserPrincipalLookupService;
import java.nio.file.spi.FileSystemProvider;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Real file events arrive after an unknown time (up to seconds on macOS), so a scripted watch service replaces them here.
 */
class DirectoryWatcherTest {

    private static final Path DIRECTORY = Path.of("watched");
    /** Never really waits, because the scripted watch service answers immediately. A short period could be over too early on a busy computer, and the watcher would skip a part of the script. */
    private static final Duration QUIET_PERIOD = Duration.ofHours(1L);

    @TempDir
    Path realDirectory;

    @Test
    void collectsChangesUntilNothingChangesAnymore() {
        ScriptedWatchService service = new ScriptedWatchService(key(true, "a.txt"), key(true, "b.txt", "a.txt"), null, key(true, "c.txt"), null);
        assertEquals(List.of(paths("a.txt", "b.txt"), paths("c.txt")), run(service));
        assertTrue(service.closed);
    }

    @Test
    void ignoresTheTemporaryFilesOfFileUtils() {
        assertEquals(List.of(paths("a.txt")), run(new ScriptedWatchService(key(true, ".persephone-1f.tmp"), null, key(true, ".persephone-2e.tmp", "a.txt"), null)));
    }

    @Test
    void reportsTheDirectoryItselfAfterTooManyChanges() {
        assertEquals(List.of(Set.of(DIRECTORY)), run(new ScriptedWatchService(key(true, (String) null), null)));
    }

    @Test
    void reportsTheLastChangesAndStopsWhenTheDirectoryGetsDeleted() {
        List<Set<Path>> changes = new ArrayList<>();
        List<Runnable> mainThread = new ArrayList<>();
        ScriptedWatchService service = new ScriptedWatchService(key(false, "a.txt"));
        DirectoryWatcher watcher = new DirectoryWatcher(DIRECTORY, service, QUIET_PERIOD, mainThread::add, changes::add);
        assertTrue(watcher.isActive());
        watcher.run();
        assertFalse(watcher.isActive());
        assertTrue(service.closed);
        mainThread.forEach(Runnable::run);
        assertEquals(List.of(paths("a.txt")), changes);
    }

    @Test
    void neverCallsTheListenerAfterClosing() {
        List<Set<Path>> changes = new ArrayList<>();
        List<Runnable> mainThread = new ArrayList<>();
        DirectoryWatcher watcher = new DirectoryWatcher(DIRECTORY, new ScriptedWatchService(key(true, "a.txt"), null), QUIET_PERIOD, mainThread::add, changes::add);
        watcher.run();
        watcher.close();
        assertEquals(1, mainThread.size());
        mainThread.forEach(Runnable::run);
        assertEquals(List.of(), changes);
    }

    @Test
    void keepsWatchingAfterTheListenerFailed() {
        List<Set<Path>> changes = new ArrayList<>();
        new DirectoryWatcher(DIRECTORY, new ScriptedWatchService(key(true, "a.txt"), null, key(true, "b.txt"), null), QUIET_PERIOD, Runnable::run, paths -> {
            changes.add(paths);
            throw new IllegalStateException("simulated");
        }).run();
        assertEquals(List.of(paths("a.txt"), paths("b.txt")), changes);
    }

    @Test
    void isNotActiveAnymoreAfterACrash() {
        DirectoryWatcher watcher = new DirectoryWatcher(DIRECTORY, new ScriptedWatchService(key(true, "a.txt"), null), QUIET_PERIOD, Runnable::run, paths -> {
            throw new NoClassDefFoundError("simulated");
        });
        assertThrows(NoClassDefFoundError.class, watcher::run);
        assertFalse(watcher.isActive());
    }

    @Test
    void reportsChangesEvenIfTheyNeverStop() {
        // With a quiet period of 0, the longest possible delay is over right after the first change
        List<Set<Path>> changes = new ArrayList<>();
        new DirectoryWatcher(DIRECTORY, new ScriptedWatchService(key(true, "a.txt"), key(true, "b.txt")), Duration.ZERO, Runnable::run, changes::add).run();
        assertEquals(List.of(paths("a.txt"), paths("b.txt")), changes);
    }

    @Test
    void startsAndStopsWithRealDirectories() throws Exception {
        DirectoryWatcher watcher = DirectoryWatcher.start(this.realDirectory, Duration.ofMillis(1L), Runnable::run, paths -> {});
        assertTrue(watcher.isActive());
        watcher.close();
        watcher.close();
        assertFalse(watcher.isActive());
        assertThrows(NoSuchFileException.class, () -> DirectoryWatcher.start(this.realDirectory.resolve("missing"), Duration.ZERO, Runnable::run, paths -> {}));
    }

    @Test
    void tellsWhyItCantStartIfClosingFailsToo() {
        IOException problem = new IOException("no more directories can get watched");
        IOException closeProblem = new IOException("closing");
        WatchService service = fake(WatchService.class, (proxy, method, arguments) -> {
            throw closeProblem;
        });
        Path directory = fake(Path.class, (proxy, method, arguments) -> {
            if (method.getName().equals("getFileSystem")) return new WatchedDrive(service);
            throw problem;
        });
        assertSame(problem, assertThrows(IOException.class, () -> DirectoryWatcher.start(directory, QUIET_PERIOD, Runnable::run, paths -> {})));
        assertArrayEquals(new Throwable[] {closeProblem}, problem.getSuppressed());
    }

    private static <T> T fake(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(DirectoryWatcherTest.class.getClassLoader(), new Class<?>[] {type}, handler));
    }

    private static List<Set<Path>> run(ScriptedWatchService service) {
        List<Set<Path>> changes = new ArrayList<>();
        new DirectoryWatcher(DIRECTORY, service, QUIET_PERIOD, Runnable::run, changes::add).run();
        return changes;
    }

    private static Set<Path> paths(String... names) {
        return Set.copyOf(Arrays.stream(names).map(DIRECTORY::resolve).toList());
    }

    /**
     * @param names The names of the changed files. NULL means that there were too many changes.
     */
    private static WatchKey key(boolean directoryExists, String... names) {
        return new ScriptedWatchKey(directoryExists, Arrays.stream(names).<WatchEvent<?>>map(ScriptedWatchEvent::new).toList());
    }

    /**
     * Returns the keys in their order. NULL is a quiet period, and after the last key the service counts as closed.
     */
    private static final class ScriptedWatchService implements WatchService {

        private final Deque<List<WatchKey>> keys = new ArrayDeque<>();
        private boolean closed = false;

        private ScriptedWatchService(WatchKey... keys) {
            for (WatchKey key : keys) this.keys.add((key != null) ? List.of(key) : List.of());
        }

        @Override
        public WatchKey take() {
            if (this.keys.isEmpty()) throw new ClosedWatchServiceException();
            return this.keys.poll().getFirst();
        }

        @Override
        public WatchKey poll(long timeout, TimeUnit unit) {
            if (this.keys.isEmpty()) throw new ClosedWatchServiceException();
            List<WatchKey> key = this.keys.poll();
            return key.isEmpty() ? null : key.getFirst();
        }

        @Override
        public WatchKey poll() {
            throw new UnsupportedOperationException();
        }

        @Override
        public void close() {
            this.closed = true;
        }

    }

    private record ScriptedWatchKey(boolean directoryExists, List<WatchEvent<?>> events) implements WatchKey {

        @Override
        public boolean isValid() {
            return this.directoryExists;
        }

        @Override
        public List<WatchEvent<?>> pollEvents() {
            return this.events;
        }

        @Override
        public boolean reset() {
            return this.directoryExists;
        }

        @Override
        public void cancel() {
        }

        @Override
        public Watchable watchable() {
            return DIRECTORY;
        }

    }

    private record ScriptedWatchEvent(String name) implements WatchEvent<Object> {

        @Override
        @SuppressWarnings("unchecked")
        public Kind<Object> kind() {
            return (Kind<Object>) (Kind<?>) ((this.name != null) ? StandardWatchEventKinds.ENTRY_MODIFY : StandardWatchEventKinds.OVERFLOW);
        }

        @Override
        public int count() {
            return 1;
        }

        @Override
        public Object context() {
            return (this.name != null) ? Path.of(this.name) : null;
        }

    }

    /** A drive that can only create this one watch service. */
    private static final class WatchedDrive extends FileSystem {

        private final WatchService service;

        private WatchedDrive(WatchService service) {
            this.service = service;
        }

        @Override
        public WatchService newWatchService() {
            return this.service;
        }

        @Override
        public FileSystemProvider provider() {
            return null;
        }

        @Override
        public void close() {
        }

        @Override
        public boolean isOpen() {
            return true;
        }

        @Override
        public boolean isReadOnly() {
            return false;
        }

        @Override
        public String getSeparator() {
            return "/";
        }

        @Override
        public Iterable<Path> getRootDirectories() {
            return List.of();
        }

        @Override
        public Iterable<FileStore> getFileStores() {
            return List.of();
        }

        @Override
        public Set<String> supportedFileAttributeViews() {
            return Set.of();
        }

        @Override
        public Path getPath(String first, String... more) {
            return null;
        }

        @Override
        public PathMatcher getPathMatcher(String syntaxAndPattern) {
            return null;
        }

        @Override
        public UserPrincipalLookupService getUserPrincipalLookupService() {
            return null;
        }

    }

}
