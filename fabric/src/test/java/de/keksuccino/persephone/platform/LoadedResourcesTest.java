package de.keksuccino.persephone.platform;

import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Timeout(10)
class LoadedResourcesTest {

    @Test
    void collectsTheFilesOfAllPacksOnce() {
        ResourceManager manager = TestPackResources.createManager(new TestPackResources("alpha:root.txt", "alpha:textures/a.png", "alpha:textures/a.png.mcmeta"), new TestPackResources("alpha:root.txt", "beta:sounds/b.ogg"));
        Set<Identifier> locations = ResourceLocationCollector.collect(manager);
        assertEquals(locations("alpha:root.txt", "alpha:textures/a.png", "beta:sounds/b.ogg"), locations);
        assertThrows(UnsupportedOperationException.class, locations::clear);
    }

    @Test
    void packsOnlyHideFilesOfPacksBelowThem() {
        TestPackResources low = new TestPackResources("alpha:hidden/removed.png", "alpha:hidden/replaced.png", "alpha:kept.png", "beta:hidden/kept.png");
        TestPackResources high = new TestPackResources("alpha:hidden/replaced.png").hide("alpha", "hidden/");
        assertEquals(locations("alpha:hidden/replaced.png", "alpha:kept.png", "beta:hidden/kept.png"), ResourceLocationCollector.collect(TestPackResources.createManager(low, high)));
        TestPackResources filterOnly = new TestPackResources().hide("alpha", "");
        assertEquals(locations("beta:hidden/kept.png"), ResourceLocationCollector.collect(TestPackResources.createManager(low, filterOnly)));
    }

    @Test
    void brokenPacksKeepWhatTheyReportedBeforeTheyFailed() {
        TestPackResources broken = new TestPackResources("alpha:before.txt") {
            @Override
            public Set<String> getNamespaces(PackType type) {
                return Set.of("alpha", "INVALID", "other");
            }
            @Override
            public void listResources(PackType type, String namespace, String directory, ResourceOutput output) {
                super.listResources(type, namespace, directory, output);
                output.accept(Identifier.parse("wrong:namespace.txt"), null);
                throw new IllegalStateException("Expected");
            }
        };
        TestPackResources unusable = new TestPackResources() {
            @Override
            public Set<String> getNamespaces(PackType type) {
                throw new IllegalStateException("Expected");
            }
        };
        assertEquals(locations("alpha:before.txt", "beta:healthy.txt"), ResourceLocationCollector.collect(TestPackResources.createManager(broken, unusable, new TestPackResources("beta:healthy.txt"))));
    }

    @Test
    void reusesTheResultUntilTheNextReload() {
        AtomicInteger loadCount = new AtomicInteger();
        LoadedResources resources = new LoadedResources(() -> TestPackResources.createManager(new TestPackResources("alpha:" + loadCount.incrementAndGet())));
        Set<Identifier> first = resources.load().join();
        assertEquals(locations("alpha:1"), first);
        assertSame(first, resources.load().join());
        resources.clear();
        assertEquals(locations("alpha:2"), resources.load().join());
    }

    @Test
    void resultsFromBeforeAReloadAreNotKept() throws InterruptedException {
        AtomicInteger loadCount = new AtomicInteger();
        CountDownLatch firstStarted = new CountDownLatch(1);
        CountDownLatch reloaded = new CountDownLatch(1);
        LoadedResources resources = new LoadedResources(() -> {
            int load = loadCount.incrementAndGet();
            if (load == 1) {
                firstStarted.countDown();
                awaitUninterruptibly(reloaded);
            }
            return TestPackResources.createManager(new TestPackResources("alpha:" + load));
        });
        CompletableFuture<Set<Identifier>> outdated = resources.load();
        firstStarted.await();
        resources.clear();
        CompletableFuture<Set<Identifier>> current = resources.load();
        assertEquals(locations("alpha:2"), current.join());
        reloaded.countDown();
        assertEquals(locations("alpha:1"), outdated.join());
        assertEquals(locations("alpha:2"), resources.load().join());
    }

    private static void awaitUninterruptibly(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static Set<Identifier> locations(String... locations) {
        return Stream.of(locations).map(Identifier::parse).collect(Collectors.toSet());
    }

}
