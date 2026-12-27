package de.keksuccino.persephone.web;

import com.sun.net.httpserver.HttpExchange;
import de.keksuccino.persephone.file.FileConflictStrategy;
import de.keksuccino.persephone.file.FileTaskProgress;
import de.keksuccino.persephone.file.HashAlgorithm;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Timeout(20)
class WebDownloadTest {

    private static final WebRetry FAST_RETRY = new WebRetry(2, Duration.ofMillis(1L), Duration.ofMillis(5L));
    private static final byte[] DATA = createData(1, 300_000);
    private static final byte[] NEW_DATA = createData(2, 300_000);

    @TempDir
    Path directory;
    private WebTestServer server;
    private Path file;
    private byte[] content = DATA;
    /** After how many bytes the server closes the connection. */
    private int breakAfter = Integer.MAX_VALUE;
    private boolean supportsRanges = true;
    private String etag = "\"v1\"";

    @BeforeEach
    void start() throws IOException {
        this.server = new WebTestServer();
        this.server.on("/file.bin", this::sendFile);
        this.file = this.directory.resolve("target/file.bin");
    }

    @AfterEach
    void stop() {
        this.server.close();
    }

    private static byte[] createData(long seed, int size) {
        byte[] data = new byte[size];
        new Random(seed).nextBytes(data);
        return data;
    }

    private void sendFile(HttpExchange exchange) throws IOException {
        if (this.etag != null) exchange.getResponseHeaders().set("ETag", this.etag);
        String range = exchange.getRequestHeaders().getFirst("Range");
        int start = ((range != null) && this.supportsRanges) ? Integer.parseInt(range.replaceAll("\\D", "")) : 0;
        if (start >= this.content.length) {
            WebTestServer.respond(exchange, 416, "");
            return;
        }
        if (start > 0) exchange.getResponseHeaders().set("Content-Range", "bytes " + start + "-" + (this.content.length - 1) + "/" + this.content.length);
        exchange.sendResponseHeaders((start > 0) ? 206 : 200, this.content.length - start);
        exchange.getResponseBody().write(this.content, start, Math.min(this.breakAfter, this.content.length - start));
        exchange.getResponseBody().flush();
    }

    private WebDownload download() {
        return WebDownload.of(WebRequest.get(this.server.url("/file.bin")).limits(WebLimits.DOWNLOAD).retry(FAST_RETRY)).to(this.file);
    }

    private static Checksum checksum(byte[] data) {
        return Checksum.of(HashAlgorithm.SHA_256.hash(data));
    }

    private List<String> listFiles() throws IOException {
        if (!Files.isDirectory(this.file.getParent())) return List.of();
        try (Stream<Path> files = Files.list(this.file.getParent())) {
            return files.map(path -> path.getFileName().toString()).sorted().toList();
        }
    }

    @Test
    void downloadsFiles() throws Exception {
        FileTaskProgress progress = new FileTaskProgress();
        WebDownload.Result result = this.download().checksum(checksum(DATA)).progress(progress).runAsync().get();
        assertEquals(new WebDownload.Result(this.file, true), result);
        assertArrayEquals(DATA, Files.readAllBytes(this.file));
        assertEquals(DATA.length, progress.getProcessedBytes());
        assertEquals(DATA.length, progress.getTotalBytes());
        assertEquals(List.of("file.bin"), this.listFiles());
        assertEquals("identity", this.server.lastRequest().header("Accept-Encoding"));
        // Already is the right file, so there is nothing to do
        assertFalse(this.download().checksum(checksum(DATA)).run().downloaded());
        assertEquals(1, this.server.requests.size());
    }

    @Test
    void usesTheNameOfTheServerButNeverItsPath() throws IOException {
        this.server.on("/evil", exchange -> {
            exchange.getResponseHeaders().set("Content-Disposition", "attachment; filename=\"../../evil.txt\"");
            WebTestServer.respond(exchange, 200, "x");
        });
        Path target = this.directory.resolve("names");
        assertEquals(target.resolve("evil.txt"), WebDownload.of(this.server.url("/evil")).intoDirectory(target).run().file());
        assertEquals(target.resolve("evil_1.txt"), WebDownload.of(this.server.url("/evil")).intoDirectory(target).onConflict(FileConflictStrategy.RENAME).run().file());
        assertFalse(WebDownload.of(this.server.url("/evil")).intoDirectory(target).onConflict(FileConflictStrategy.SKIP).run().downloaded());
        assertThrows(FileAlreadyExistsException.class, () -> WebDownload.of(this.server.url("/evil")).intoDirectory(target).onConflict(FileConflictStrategy.FAIL).run());
        assertFalse(Files.exists(this.directory.resolve("evil.txt")));
    }

    @Test
    void keepsTheOldFileIfSomethingFails() throws IOException {
        Files.createDirectories(this.file.getParent());
        Files.writeString(this.file, "old");
        assertThrows(IOException.class, () -> this.download().checksum(checksum(NEW_DATA)).run());
        this.breakAfter = 1000;
        this.etag = null;
        assertThrows(IOException.class, () -> this.download().run());
        assertThrows(WebStatusException.class, () -> WebDownload.of(this.server.url("/missing")).to(this.file).run());
        assertThrows(WebSizeLimitException.class, () -> WebDownload.of(WebRequest.get(this.server.url("/file.bin")).limits(WebLimits.DOWNLOAD.withMaxBytes(1000L))).to(this.file).run());
        assertEquals("old", Files.readString(this.file));
        assertEquals(List.of("file.bin"), this.listFiles());
    }

    @Test
    void checksForConflictsBeforeDownloading() throws IOException {
        Files.createDirectories(this.file);
        assertThrows(FileAlreadyExistsException.class, () -> this.download().run());
        Files.delete(this.file);
        Files.writeString(this.file, "old");
        assertFalse(this.download().onConflict(FileConflictStrategy.SKIP).run().downloaded());
        assertThrows(FileAlreadyExistsException.class, () -> this.download().onConflict(FileConflictStrategy.FAIL).run());
        assertTrue(this.server.requests.isEmpty());
    }

    @Test
    void continuesAfterBrokenConnections() throws IOException {
        this.breakAfter = 120_000;
        FileTaskProgress progress = new FileTaskProgress();
        assertTrue(this.download().checksum(checksum(DATA)).progress(progress).run().downloaded());
        assertArrayEquals(DATA, Files.readAllBytes(this.file));
        assertEquals(3, this.server.requests.size());
        assertNull(this.server.requests.get(0).header("Range"));
        assertEquals("bytes=119999-", this.server.requests.get(1).header("Range"));
        assertEquals(DATA.length, progress.getProcessedBytes());
        assertEquals(DATA.length, progress.getTotalBytes());
    }

    @Test
    void startsAgainIfTheServerCanNotContinue() throws IOException {
        this.supportsRanges = false;
        AtomicInteger count = new AtomicInteger();
        this.server.on("/flaky", exchange -> {
            this.breakAfter = (count.incrementAndGet() == 1) ? 100_000 : Integer.MAX_VALUE;
            this.sendFile(exchange);
        });
        FileTaskProgress progress = new FileTaskProgress();
        WebDownload.of(WebRequest.get(this.server.url("/flaky")).retry(FAST_RETRY)).to(this.file).progress(progress).run();
        assertArrayEquals(DATA, Files.readAllBytes(this.file));
        assertEquals(DATA.length, progress.getProcessedBytes());
    }

    @Test
    void resumesInTheNextRun() throws IOException {
        this.breakAfter = 50_000;
        assertThrows(IOException.class, () -> this.download().resumable().run());
        assertEquals(1, this.listFiles().size());
        this.breakAfter = Integer.MAX_VALUE;
        this.server.requests.clear();
        assertTrue(this.download().resumable().run().downloaded());
        assertArrayEquals(DATA, Files.readAllBytes(this.file));
        assertEquals(1, this.server.requests.size());
        assertEquals("bytes=149997-", this.server.lastRequest().header("Range"));
        assertEquals(List.of("file.bin"), this.listFiles());
    }

    @ParameterizedTest
    @ValueSource(ints = {300_000, 100_000})
    void neverMixesDifferentVersions(int newSize) throws IOException {
        this.breakAfter = 50_000;
        assertThrows(IOException.class, () -> this.download().resumable().run());
        this.breakAfter = Integer.MAX_VALUE;
        this.content = Arrays.copyOf(NEW_DATA, newSize);
        this.etag = "\"v2\"";
        assertTrue(this.download().resumable().run().downloaded());
        assertArrayEquals(this.content, Files.readAllBytes(this.file));
        assertEquals(List.of("file.bin"), this.listFiles());
    }

    @Test
    void usesMirrorsWithoutTellingThemTheLogin() throws IOException {
        try (WebTestServer mirror = new WebTestServer()) {
            mirror.onText("/file.bin", "mirror").onText("/broken", "wrong");
            this.server.on("/down", exchange -> WebTestServer.respond(exchange, 500, ""));
            WebRequest request = WebRequest.get(this.server.url("/down")).retry(WebRetry.NONE).bearerAuth("token");
            Checksum expected = checksum("mirror".getBytes());
            assertTrue(WebDownload.of(request).to(this.file).checksum(expected).mirrors(mirror.url("/broken"), mirror.url("/file.bin")).run().downloaded());
            assertEquals("mirror", Files.readString(this.file));
            assertEquals("Bearer token", this.server.lastRequest().header("Authorization"));
            assertNull(mirror.lastRequest().header("Authorization"));
            IOException failure = assertThrows(IOException.class, () -> WebDownload.of(request).to(this.file).checksum(checksum(DATA)).mirrors(mirror.url("/broken")).run());
            assertEquals(1, failure.getSuppressed().length);
        }
    }

    @Test
    void readsChecksumsFromTheServer() throws IOException {
        this.server.onText("/file.bin.sha256", checksum(DATA).hash() + "  file.bin\n").onText("/wrong.sha256", checksum(NEW_DATA).hash());
        assertTrue(this.download().checksumFrom(this.server.url("/file.bin.sha256")).run().downloaded());
        assertThrows(IOException.class, () -> this.download().checksumFrom(this.server.url("/wrong.sha256")).run());
        assertArrayEquals(DATA, Files.readAllBytes(this.file));
    }

    @Test
    void onlyLoadsNewerFiles() throws IOException {
        this.server.on("/dated", exchange -> {
            String lastModified = "Thu, 01 Jan 2026 00:00:10 GMT";
            boolean unchanged = lastModified.equals(exchange.getRequestHeaders().getFirst("If-Modified-Since"));
            exchange.getResponseHeaders().set("Last-Modified", lastModified);
            WebTestServer.respond(exchange, unchanged ? 304 : 200, unchanged ? "" : "x");
        });
        WebDownload download = WebDownload.of(this.server.url("/dated")).to(this.file).onlyIfNewer();
        assertTrue(download.run().downloaded());
        assertFalse(download.run().downloaded());
        assertEquals("x", Files.readString(this.file));
    }

    @Test
    void cancellingLeavesNothingBehind() throws Exception {
        FileTaskProgress progress = new FileTaskProgress();
        this.server.on("/endless", exchange -> {
            exchange.sendResponseHeaders(200, 0);
            for (int i = 0; i < 1000; i++) {
                exchange.getResponseBody().write(new byte[10_000]);
                if (i == 100) progress.requestCancel();
            }
        });
        assertThrows(CancellationException.class, () -> WebDownload.of(this.server.url("/endless")).to(this.file).progress(progress).run());
        assertEquals(List.of(), this.listFiles());
    }

    // ---------------------------------------- Unusual servers ----------------------------------------

    private void sendPart(HttpExchange exchange, int start, int end) throws IOException {
        exchange.getResponseHeaders().set("ETag", this.etag);
        exchange.getResponseHeaders().set("Content-Range", "bytes " + start + "-" + (end - 1) + "/" + DATA.length);
        WebTestServer.respond(exchange, 206, Arrays.copyOfRange(DATA, start, end));
    }

    private static int getStart(HttpExchange exchange) {
        String range = exchange.getRequestHeaders().getFirst("Range");
        return (range != null) ? Integer.parseInt(range.replaceAll("\\D", "")) : 0;
    }

    @Test
    void asksAgainIfTheServerOnlySendsAPart() throws IOException {
        this.server.on("/parts", exchange -> this.sendPart(exchange, getStart(exchange), Math.min(DATA.length, getStart(exchange) + 70_000)));
        assertTrue(WebDownload.of(this.server.url("/parts")).to(this.file).run().downloaded());
        assertArrayEquals(DATA, Files.readAllBytes(this.file));
        assertEquals(5, this.server.requests.size());
    }

    @Test
    void givesUpIfTheServerNeverSendsTheRest() {
        this.server.on("/stuck", exchange -> this.sendPart(exchange, Math.min(getStart(exchange), 999), 1000));
        assertThrows(IOException.class, () -> WebDownload.of(WebRequest.get(this.server.url("/stuck")).retry(FAST_RETRY)).to(this.file).run());
        assertFalse(Files.exists(this.file));
    }

    @Test
    void overallTimeoutIncludesAllRetries() {
        this.breakAfter = 10;
        WebRequest request = WebRequest.get(this.server.url("/file.bin")).retry(new WebRetry(1000, Duration.ofMillis(20L), Duration.ofMillis(20L))).limits(WebLimits.DOWNLOAD.withOverallTimeout(Duration.ofMillis(200L)));
        long start = System.nanoTime();
        assertThrows(IOException.class, () -> WebDownload.of(request).to(this.file).mirrors(this.server.url("/file.bin")).run());
        assertTrue((System.nanoTime() - start) < Duration.ofSeconds(5L).toNanos());
    }

    @Test
    void continuesWithoutRangesIfTheServerRejectsThem() throws IOException {
        this.server.on("/no-ranges", exchange -> {
            this.breakAfter = (this.server.requests.size() == 1) ? 1000 : Integer.MAX_VALUE;
            if (exchange.getRequestHeaders().containsKey("Range")) {
                WebTestServer.respond(exchange, 400, "No ranges");
            } else {
                this.sendFile(exchange);
            }
        });
        WebDownload.of(WebRequest.get(this.server.url("/no-ranges")).retry(FAST_RETRY)).to(this.file).run();
        assertArrayEquals(DATA, Files.readAllBytes(this.file));
    }

    @Test
    void damagedPartialFilesOnlyCostTime() throws IOException {
        String url = this.server.url("/file.bin");
        Path partialFilePath;
        try (PartialFile partialFile = PartialFile.open(Files.createDirectories(this.file.getParent()), url, true)) {
            partialFile.restart(this.etag + " " + DATA.length);
            partialFilePath = partialFile.getFile();
        }
        Files.write(partialFilePath, NEW_DATA);
        this.download().resumable().checksum(checksum(DATA)).run();
        assertArrayEquals(DATA, Files.readAllBytes(this.file));
        assertEquals(2, this.server.requests.size());
        assertEquals(List.of("file.bin"), this.listFiles());
    }

    @Test
    void completePartialFilesGetUsed() throws IOException {
        Path partialFilePath;
        try (PartialFile partialFile = PartialFile.open(Files.createDirectories(this.file.getParent()), this.server.url("/file.bin"), true)) {
            partialFile.restart(this.etag + " " + DATA.length);
            partialFilePath = partialFile.getFile();
        }
        Files.write(partialFilePath, DATA);
        this.download().resumable().run();
        assertArrayEquals(DATA, Files.readAllBytes(this.file));
        assertEquals("bytes=299999-", this.server.lastRequest().header("Range"));
    }

    @Test
    void archivesStayPacked() throws IOException {
        byte[] archive = WebTestServer.gzip(DATA);
        this.server.on("/mod.tar.gz", exchange -> {
            exchange.getResponseHeaders().set("Content-Encoding", "x-gzip");
            WebTestServer.respond(exchange, 200, archive);
        });
        Path target = WebDownload.of(this.server.url("/mod.tar.gz")).intoDirectory(this.directory).run().file();
        assertArrayEquals(archive, Files.readAllBytes(target));
    }

    // ---------------------------------------- Safety ----------------------------------------

    @Test
    void mirrorsNeverGetQueryParameters() throws IOException {
        this.server.on("/down", exchange -> WebTestServer.respond(exchange, 404, ""));
        this.server.onText("/file.sha256", HashAlgorithm.SHA_256.hash(DATA));
        WebRequest request = WebRequest.get(this.server.url("/down")).query("api_key", "secret");
        WebDownload.of(request).mirrors(this.server.url("/file.bin")).checksumFrom(this.server.url("/file.sha256")).to(this.file).run();
        assertEquals(List.of("/file.sha256", "/down?api_key=secret", "/file.bin"), this.server.requests.stream().map(WebTestServer.Request::uri).toList());
    }

    @Test
    void listenersCanRejectFiles() throws IOException {
        List<Path> targets = new ArrayList<>();
        WebDownload download = WebDownload.of(this.server.url("/file.bin")).mirrors(this.server.url("/file.bin")).intoDirectory(this.directory).onStart((info, target) -> {
            assertEquals(DATA.length, info.size());
            targets.add(target);
            throw new IOException("Rejected");
        });
        assertThrows(IOException.class, download::run);
        assertEquals(List.of(this.directory.resolve("file.bin")), targets);
        assertFalse(Files.exists(targets.getFirst()));
    }

    @Test
    void onlyFollowsLinksOfTheCaller() throws IOException {
        Path realFile = Files.writeString(this.directory.resolve("real.txt"), "old");
        Path downloads = Files.createDirectory(this.directory.resolve("downloads"));
        Path link;
        try {
            link = Files.createSymbolicLink(downloads.resolve("file.bin"), realFile);
        } catch (IOException | UnsupportedOperationException ex) {
            Assumptions.abort("Links are not supported here");
            return;
        }
        WebDownload.of(this.server.url("/file.bin")).intoDirectory(downloads).run();
        assertEquals("old", Files.readString(realFile));
        assertArrayEquals(DATA, Files.readAllBytes(link));
        Files.delete(link);
        Files.createSymbolicLink(link, realFile);
        WebDownload.of(this.server.url("/file.bin")).to(link).run();
        assertTrue(Files.isSymbolicLink(link));
        assertArrayEquals(DATA, Files.readAllBytes(realFile));
    }

    @Test
    void twoDownloadsNeverShareAFile() throws IOException {
        Path lockFile = this.directory.resolve("lock.tmp");
        try (PartialFileLock lock = PartialFileLock.tryAcquire(lockFile)) {
            assertNotNull(lock);
            assertNull(PartialFileLock.tryAcquire(lockFile));
        }
        assertFalse(Files.exists(lockFile));
        String url = this.server.url("/file.bin");
        try (PartialFile first = PartialFile.open(this.directory, url, true); PartialFile second = PartialFile.open(this.directory, url, true)) {
            first.restart("v1");
            second.restart("v1");
            assertNotEquals(first.getFile(), second.getFile());
        }
    }

    @Test
    void deletesForgottenPartialFiles() throws IOException {
        Path oldFile = Files.writeString(this.directory.resolve(".persephone-download-0123456789abcdef-0123456789abcdef.tmp"), "old");
        Path newFile = Files.writeString(this.directory.resolve(".persephone-download-1123456789abcdef-0123456789abcdef.tmp"), "new");
        Files.setLastModifiedTime(oldFile, FileTime.from(Instant.now().minus(Duration.ofDays(30L))));
        WebDownload.of(this.server.url("/file.bin")).intoDirectory(this.directory).run();
        assertFalse(Files.exists(oldFile));
        assertTrue(Files.exists(newFile));
    }

}
