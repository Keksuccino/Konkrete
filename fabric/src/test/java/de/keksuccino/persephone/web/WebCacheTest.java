package de.keksuccino.persephone.web;

import com.sun.net.httpserver.HttpExchange;
import de.keksuccino.persephone.threading.RefreshingCache.State;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Timeout(20)
class WebCacheTest {

    @TempDir
    Path directory;
    private WebTestServer server;
    private String url;
    private volatile String content = "one";
    private volatile int status = 200;

    @BeforeEach
    void start() throws IOException {
        this.server = new WebTestServer();
        this.server.on("/text", this::sendText);
        this.url = this.server.url("/text");
    }

    @AfterEach
    void stop() {
        this.server.close();
    }

    private void sendText(HttpExchange exchange) throws IOException {
        String etag = "\"" + this.content + "\"";
        boolean unchanged = etag.equals(exchange.getRequestHeaders().getFirst("If-None-Match"));
        exchange.getResponseHeaders().set("ETag", etag);
        if (this.status != 200) {
            WebTestServer.respond(exchange, this.status, "error");
        } else {
            WebTestServer.respond(exchange, unchanged ? 304 : 200, unchanged ? "" : this.content);
        }
    }

    private WebRequest request() {
        return WebRequest.get(this.url).retry(WebRetry.NONE);
    }

    private List<Path> listFiles() throws IOException {
        try (Stream<Path> files = Files.list(this.directory)) {
            return files.toList();
        }
    }

    // ---------------------------------------- Memory ----------------------------------------

    @Test
    void onlyDecodesChangedContent() throws Exception {
        AtomicInteger decodes = new AtomicInteger();
        WebCache<String> cache = WebCache.builder(content -> content.text() + decodes.incrementAndGet()).build();
        assertNull(cache.get(this.url));
        assertEquals("one1", cache.refresh(this.url).get());
        assertEquals("one1", cache.refresh(this.url).get());
        assertEquals("\"one\"", this.server.lastRequest().header("If-None-Match"));
        this.content = "two";
        assertEquals("two2", cache.refresh(this.url).get());
        assertEquals("two2", cache.get(this.url));
    }

    @Test
    void keepsOldContentIfTheServerFails() throws Exception {
        WebCache<String> cache = WebCache.builder(WebContent::text).requestOptions(request -> request.retry(WebRetry.NONE)).build();
        cache.refresh(this.url).get();
        this.status = 500;
        assertThrows(Exception.class, () -> cache.refresh(this.url).get());
        assertEquals("one", cache.get(this.url));
        assertEquals(State.LOADED, cache.getState(this.url));
        assertNotNull(cache.getFailure(this.url));
    }

    @Test
    void showsContentFromTheDriveUntilTheServerAnswers() throws Exception {
        WebDiskCache diskCache = new WebDiskCache(this.directory, 1000L);
        diskCache.fetch(this.request(), Duration.ZERO);
        this.content = "two";
        this.server.requests.clear();
        WebCache<String> cache = WebCache.builder(WebContent::text).diskCache(diskCache).build();
        // The first load only reads the drive
        assertEquals("one", cache.load(this.url).get());
        assertEquals(0, this.server.requests.size());
        assertEquals("one", cache.get(this.url));
        while (!"two".equals(cache.get(this.url))) Thread.sleep(1L);
        assertEquals(1, this.server.requests.size());
        assertEquals("two", diskCache.read(this.url).text());
    }

    // ---------------------------------------- Drive ----------------------------------------

    @Test
    void onlyAsksTheServerIfNeeded() throws IOException {
        WebDiskCache cache = new WebDiskCache(this.directory, 1000L);
        assertNull(cache.read(this.url));
        assertEquals("one", cache.fetch(this.request(), Duration.ofHours(1L)).text());
        assertEquals("one", cache.fetch(this.request(), Duration.ofHours(1L)).text());
        assertEquals(1, this.server.requests.size());
        Path file = this.listFiles().getFirst();
        Files.setLastModifiedTime(file, FileTime.from(Instant.now().minus(Duration.ofHours(2L))));
        assertEquals("one", cache.fetch(this.request(), Duration.ofHours(1L)).text());
        assertEquals("\"one\"", this.server.lastRequest().header("If-None-Match"));
        // The server confirmed that the content is up to date, so it counts as new now
        assertEquals("one", cache.fetch(this.request(), Duration.ofHours(1L)).text());
        assertEquals(2, this.server.requests.size());
        this.content = "two";
        assertEquals("two", cache.fetch(this.request(), Duration.ZERO).text());
        assertEquals("two", cache.read(this.url).text());
        assertEquals(1, this.listFiles().size());
    }

    @Test
    void worksOffline() throws IOException {
        WebDiskCache cache = new WebDiskCache(this.directory, 1000L);
        cache.fetch(this.request(), Duration.ZERO);
        this.status = 503;
        assertEquals("one", cache.fetch(this.request(), Duration.ZERO).text());
        this.status = 404;
        assertThrows(WebStatusException.class, () -> cache.fetch(this.request(), Duration.ZERO));
        assertNull(cache.read(this.url), "Content that doesn't exist anymore should not come back");
        this.status = 200;
        cache.fetch(this.request(), Duration.ZERO);
        this.server.close();
        assertEquals("one", cache.fetch(this.request(), Duration.ZERO).text());
        assertThrows(IOException.class, () -> cache.fetch(WebRequest.get(this.url + "/other").retry(WebRetry.NONE), Duration.ZERO));
    }

    @Test
    void ignoresBrokenFiles() throws IOException {
        WebDiskCache cache = new WebDiskCache(this.directory, 1000L);
        cache.fetch(this.request(), Duration.ZERO);
        Files.write(this.listFiles().getFirst(), new byte[] {1, 2, 3});
        assertNull(cache.read(this.url));
        assertEquals("one", cache.fetch(this.request(), Duration.ofHours(1L)).text());
        assertEquals("one", cache.read(this.url).text());
    }

    @Test
    void limitsItsSizeAndCleansUp() throws IOException {
        WebDiskCache cache = new WebDiskCache(this.directory, 1000L);
        this.server.on("/big", exchange -> WebTestServer.respond(exchange, 200, new byte[300]));
        for (int i = 0; i < 5; i++) {
            cache.fetch(WebRequest.get(this.server.url("/big" + i)), Duration.ZERO);
            for (Path file : this.listFiles()) {
                Files.setLastModifiedTime(file, FileTime.from(Files.getLastModifiedTime(file).toInstant().minusSeconds(60L)));
            }
        }
        assertEquals(2, this.listFiles().size());
        assertNull(cache.read(this.server.url("/big0")));
        assertArrayEquals(new byte[300], cache.read(this.server.url("/big4")).bytes());
        cache.retainOnly(List.of(this.server.url("/big3")));
        assertNull(cache.read(this.server.url("/big4")));
        assertNotNull(cache.read(this.server.url("/big3")));
        cache.clear();
        assertEquals(List.of(), this.listFiles());
    }

    // ---------------------------------------- Both ----------------------------------------

    @Test
    void brokenContentNeverStays() throws Exception {
        WebDiskCache diskCache = new WebDiskCache(this.directory, 1000L);
        WebCache<String> cache = WebCache.builder(content -> {
            if (content.text().equals("broken")) throw new IOException("Expected");
            return content.text();
        }).diskCache(diskCache).build();
        this.content = "broken";
        assertThrows(Exception.class, () -> cache.refresh(this.url).get());
        assertNull(diskCache.read(this.url));
        // Like content that an older version of the mod could still read
        diskCache.fetch(this.request(), Duration.ZERO);
        this.content = "one";
        assertEquals("one", cache.refresh(this.url).get());
        assertEquals("one", diskCache.read(this.url).text());
    }

    @Test
    void updatesContentFromTheDriveAfterStartingOffline() throws Exception {
        WebDiskCache diskCache = new WebDiskCache(this.directory, 1000L);
        diskCache.fetch(this.request(), Duration.ZERO);
        this.status = 503;
        WebCache<String> cache = WebCache.builder(WebContent::text).requestOptions(request -> request.retry(WebRetry.NONE)).retryAfter(Duration.ofMillis(20L)).diskCache(diskCache).build();
        assertEquals("one", cache.load(this.url).get());
        while (cache.getFailure(this.url) == null) {
            assertEquals("one", cache.get(this.url));
            Thread.sleep(1L);
        }
        this.content = "two";
        this.status = 200;
        while (!"two".equals(cache.get(this.url))) Thread.sleep(1L);
    }

    @Test
    void tellsWhichContentIsGone() throws Exception {
        List<String> removed = Collections.synchronizedList(new ArrayList<>());
        WebDiskCache diskCache = new WebDiskCache(this.directory, 1000L);
        diskCache.fetch(this.request(), Duration.ZERO);
        WebCache<String> cache = WebCache.builder(WebContent::text).diskCache(diskCache).onRemoved((url, content) -> removed.add(content)).build();
        assertEquals("one", cache.refresh(this.url).get());
        assertEquals("one", cache.refresh(this.url).get());
        assertEquals(List.of(), removed);
        this.content = "two";
        cache.refresh(this.url).get();
        cache.clear();
        assertEquals(List.of("one", "two"), removed);
    }

    @Test
    void differentWaysToWriteAUrlShareOneFile() throws IOException {
        WebDiskCache cache = new WebDiskCache(this.directory, 1000L);
        cache.fetch(this.request(), Duration.ZERO);
        assertNotNull(cache.read(this.url + "#top"));
        cache.delete(this.url.replace("http://", "HTTP://") + "#x");
        assertNull(cache.read(this.url));
    }

}
