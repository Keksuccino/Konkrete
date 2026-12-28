package de.keksuccino.persephone.threading;

import de.keksuccino.persephone.lifecycle.ClientHooks;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Timeout(10)
class ThreadingShutdownTest {

    /**
     * Closing the client is permanent, so it happens with own copies of all Persephone classes, which the other tests never see.
     */
    @Test
    void nothingRunsAfterTheClientStartedToClose() throws Exception {
        Class<?> scenario = new IsolatedClassLoader().loadClass(Scenario.class.getName());
        assertNotSame(Scenario.class, scenario);
        ((Runnable) scenario.getDeclaredConstructor().newInstance()).run();
        assertFalse(ClientHooks.isShuttingDown());
    }

    /** Has to be public, because the test and its copy of this class are in different runtime packages. */
    public static final class Scenario implements Runnable {

        private final AtomicInteger runs = new AtomicInteger();
        private final CountDownLatch started = new CountDownLatch(1);
        private final CountDownLatch interrupted = new CountDownLatch(1);

        @Override
        public void run() {
            List<ClientExecutor> executors = List.of(ClientExecutor.INSTANCE, ClientExecutor.TICK_START, ClientExecutor.TICK_END);
            ScheduledExecutorService pool = DaemonThreads.newPool("Test-Pool", 1);
            TaskTimer.BACKGROUND.runLater(Duration.ZERO, this::waitForInterrupt);
            try {
                this.started.await();
                executors.forEach(executor -> executor.execute(this.runs::incrementAndGet));
                ClientHooks.runShutdown();
                this.interrupted.await();
            } catch (InterruptedException ex) {
                throw new AssertionError(ex);
            }
            executors.forEach(executor -> executor.execute(this.runs::incrementAndGet));
            executors.forEach(ClientExecutor::runTasks);
            assertEquals(0, this.runs.get());
            assertTrue(pool.isShutdown());
            assertTrue(DaemonThreads.newPool("Test-LatePool", 1).isShutdown());
            assertTrue(TaskTimer.BACKGROUND.runLater(Duration.ZERO, this.runs::incrementAndGet).isCancelled());
            assertTrue(TaskTimer.CLIENT.runRepeatedly(Duration.ZERO, Duration.ofSeconds(1L), this.runs::incrementAndGet).isCancelled());
        }

        private void waitForInterrupt() {
            this.started.countDown();
            try {
                new CountDownLatch(1).await();
            } catch (InterruptedException ex) {
                this.interrupted.countDown();
            }
        }

    }

    private static final class IsolatedClassLoader extends ClassLoader {

        private static final String ISOLATED_PACKAGE = "de.keksuccino.persephone.";

        private IsolatedClassLoader() {
            super(ThreadingShutdownTest.class.getClassLoader());
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (!name.startsWith(ISOLATED_PACKAGE)) return super.loadClass(name, resolve);
            synchronized (this.getClassLoadingLock(name)) {
                Class<?> loadedClass = this.findLoadedClass(name);
                return (loadedClass != null) ? loadedClass : this.defineClass(name);
            }
        }

        private Class<?> defineClass(String name) throws ClassNotFoundException {
            try (InputStream input = this.getParent().getResourceAsStream(name.replace('.', '/') + ".class")) {
                if (input == null) throw new ClassNotFoundException(name);
                byte[] bytes = input.readAllBytes();
                return this.defineClass(name, bytes, 0, bytes.length);
            } catch (IOException ex) {
                throw new ClassNotFoundException(name, ex);
            }
        }

    }

}
