package de.keksuccino.persephone.web;

import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;
import de.keksuccino.persephone.file.FileTaskProgress;
import de.keksuccino.persephone.threading.BackgroundTask;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.net.MalformedURLException;
import java.net.http.HttpTimeoutException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Timeout(20)
class WebRequestTest {

    private static final WebRetry FAST_RETRY = new WebRetry(2, Duration.ofMillis(1L), Duration.ofSeconds(1L));
    private static final Duration SHORT = Duration.ofMillis(150L);

    private WebTestServer server;
    /** Lets handlers wait until the test is over. */
    private final CountDownLatch testDone = new CountDownLatch(1);

    @BeforeEach
    void start() throws IOException {
        this.server = new WebTestServer();
    }

    @AfterEach
    void stop() {
        this.testDone.countDown();
        this.server.close();
        assertEquals(0, WebExchange.getActiveCount(), "Every request has to clean up after itself");
    }

    // ---------------------------------------- Sending ----------------------------------------

    @ParameterizedTest
    @EnumSource(WebMethod.class)
    void sendsAllMethods(WebMethod method) throws IOException {
        this.server.onText("/", "ok");
        String answer = WebRequest.of(method, this.server.url("/")).fetch(WebResponse::readText);
        assertEquals((method == WebMethod.HEAD) ? "" : "ok", answer);
        assertEquals(method.name(), this.server.lastRequest().method());
    }

    @Test
    void sendsHeadersAndQueryParameters() throws IOException {
        this.server.onText("/", "ok");
        WebRequest.get(this.server.url("/a b?x=1#fragment")).query("y", "ü&").header("X-Test", "old").header("x-test", "new").basicAuth("me", "pässword").fetch(WebResponse::readText);
        WebTestServer.Request request = this.server.lastRequest();
        assertEquals("/a%20b?x=1&y=%C3%BC%26", request.uri());
        assertEquals("new", request.header("X-Test"));
        assertEquals("Basic bWU6cMOkc3N3b3Jk", request.header("Authorization"));
        assertTrue(request.header("User-Agent").startsWith("Persephone/"));
        // Some servers can't handle being asked to switch to HTTP/2
        assertNull(request.header("Upgrade"));
    }

    @Test
    void rejectsInvalidHeadersWithoutLeakingThem() {
        WebRequest request = WebRequest.get("https://example.com");
        assertFalse(assertThrows(IllegalArgumentException.class, () -> request.bearerAuth("secret\n")).getMessage().contains("secret"));
        assertThrows(IllegalArgumentException.class, () -> request.header("Bad Name", "x"));
        assertThrows(IllegalArgumentException.class, () -> request.header("Host", "example.com"));
    }

    @Test
    void sendsBodies(@TempDir Path directory) throws IOException {
        this.server.onText("/", "ok");
        JsonObject json = new JsonObject();
        json.addProperty("html", "<b>");
        json.add("nothing", JsonNull.INSTANCE);
        assertSent(WebBody.json(json), "application/json", "{\"html\":\"<b>\",\"nothing\":null}");
        assertSent(WebBody.json(List.of("<b>", 1)), "application/json", "[\"<b>\",1]");
        assertSent(WebBody.text("ü"), "text/plain; charset=utf-8", "ü");
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("a b", "1&2");
        fields.put("c", "");
        assertSent(WebBody.form(fields), "application/x-www-form-urlencoded", "a%20b=1%262&c=");
        assertSent(WebBody.file(Files.writeString(directory.resolve("image.PNG"), "data")), "image/png", "data");
        assertThrows(IOException.class, () -> WebRequest.post(this.server.url("/")).body(WebBody.file(directory.resolve("missing"))).send());
    }

    private void assertSent(WebBody body, String expectedType, String expectedText) throws IOException {
        WebRequest.post(this.server.url("/")).body(body).fetch(WebResponse::readText);
        assertEquals(expectedType, this.server.lastRequest().header("Content-Type"));
        assertEquals(expectedText, this.server.lastRequest().text());
    }

    @Test
    void sendsMultipartBodies(@TempDir Path directory) throws IOException {
        this.server.onText("/", "ok");
        Path file = Files.writeString(directory.resolve("notes.txt"), "content");
        FileTaskProgress progress = new FileTaskProgress();
        WebBody body = new MultipartBody().field("title", "Hällo").file("file", file).file("raw", "a\"\r\nb.bin", new byte[] {'x'}, "image/png").build();
        WebRequest.post(this.server.url("/")).body(body).progress(progress).fetch(WebResponse::readText);
        WebTestServer.Request request = this.server.lastRequest();
        String boundary = request.header("Content-Type").substring("multipart/form-data; boundary=".length());
        assertEquals("--" + boundary + "\r\nContent-Disposition: form-data; name=\"title\"\r\n\r\nHällo\r\n"
                + "--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"notes.txt\"\r\nContent-Type: text/plain\r\n\r\ncontent\r\n"
                + "--" + boundary + "\r\nContent-Disposition: form-data; name=\"raw\"; filename=\"a%22%0D%0Ab.bin\"\r\nContent-Type: image/png\r\n\r\nx\r\n"
                + "--" + boundary + "--\r\n", request.text());
        assertEquals(request.body().length, progress.getProcessedBytes());
        assertEquals(1.0F, progress.getProgress());
    }

    // ---------------------------------------- Reading ----------------------------------------

    @Test
    void readsTextWithTheRightEncoding() throws IOException {
        this.server.on("/latin", exchange -> {
            exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=ISO-8859-1");
            WebTestServer.respond(exchange, 200, "ü".getBytes(StandardCharsets.ISO_8859_1));
        });
        this.server.onText("/utf", "\uFEFFü\r\nb\n");
        assertEquals("ü", WebUtils.readText(this.server.url("/latin")));
        assertEquals(List.of("ü", "b"), WebUtils.readLines(this.server.url("/utf")));
    }

    @Test
    void readsJson() throws IOException {
        this.server.onText("/json", "{\"names\":[\"a\",\"b\"]}").onText("/html", "<html></html>").onText("/word", "nonsense").onText("/empty", "");
        Map<String, List<String>> value = WebRequest.get(this.server.url("/json")).fetch(response -> response.readJson(new TypeToken<Map<String, List<String>>>() {}.getType()));
        assertEquals(Map.of("names", List.of("a", "b")), value);
        assertEquals("b", WebUtils.readJson(this.server.url("/json")).getAsJsonObject().getAsJsonArray("names").get(1).getAsString());
        for (String path : List.of("/html", "/word", "/empty")) {
            assertThrows(IOException.class, () -> WebUtils.readJson(this.server.url(path)), path);
        }
    }

    @Test
    void unpacksCompressedAnswers() throws IOException {
        byte[] data = "text ".repeat(10_000).getBytes(StandardCharsets.UTF_8);
        this.server.on("/packed", exchange -> {
            exchange.getResponseHeaders().set("Content-Encoding", "gzip");
            WebTestServer.respond(exchange, 200, WebTestServer.gzip(data));
        });
        this.server.on("/empty", exchange -> {
            exchange.getResponseHeaders().set("Content-Encoding", "gzip");
            WebTestServer.respond(exchange, 200, "");
        });
        assertArrayEquals(data, WebUtils.readBytes(this.server.url("/packed"), WebLimits.TEXT));
        assertEquals("gzip", this.server.lastRequest().header("Accept-Encoding"));
        assertEquals("", WebUtils.readText(this.server.url("/empty")));
        // The limit is for the real size, because a small compressed answer can become huge
        assertThrows(WebSizeLimitException.class, () -> WebUtils.readBytes(this.server.url("/packed"), WebLimits.TEXT.withMaxBytes(data.length - 1L)));
        byte[] raw = WebRequest.get(this.server.url("/packed")).header("Accept-Encoding", "gzip").fetch(WebResponse::readBytes);
        assertArrayEquals(WebTestServer.gzip(data), raw);
    }

    @ParameterizedTest
    @CsvSource({"true", "false"})
    void limitsTheSize(boolean tellsSize) throws IOException {
        this.server.on("/", exchange -> {
            exchange.sendResponseHeaders(200, tellsSize ? 100 : 0);
            exchange.getResponseBody().write(new byte[100]);
        });
        String url = this.server.url("/");
        assertEquals(100, WebUtils.readBytes(url, WebLimits.TEXT.withMaxBytes(100L)).length);
        assertThrows(WebSizeLimitException.class, () -> WebUtils.readBytes(url, WebLimits.TEXT.withMaxBytes(99L)));
        try (InputStream in = WebUtils.openStream(url, WebLimits.TEXT.withMaxBytes(100L))) {
            assertEquals(100L, in.skip(1000L));
            assertEquals(-1, in.read());
        }
    }

    @Test
    void explainsErrors() throws IOException {
        this.server.on("/", exchange -> WebTestServer.respond(exchange, 401, "{\"error\":\"wrong login\"}"));
        WebStatusException failure = assertThrows(WebStatusException.class, () -> WebUtils.readText(this.server.url("/?token=secret")));
        assertEquals(401, failure.getStatusCode());
        assertEquals("{\"error\":\"wrong login\"}", failure.getBody());
        assertFalse(failure.getMessage().contains("secret"));
        assertEquals("fallback", WebUtils.readTextOrDefault(this.server.url("/"), "fallback"));
        try (WebResponse response = WebRequest.get(this.server.url("/")).send()) {
            assertFalse(response.isSuccessful());
            assertEquals("{\"error\":\"wrong login\"}", response.readText());
        }
        assertFalse(WebUtils.isReachable(this.server.url("/")));
        this.server.on("/there", exchange -> WebTestServer.respond(exchange, exchange.getRequestMethod().equals("HEAD") ? 405 : 200, "ok"));
        assertTrue(WebUtils.isReachable(this.server.url("/there")));
        assertFalse(WebUtils.isReachable("nonsense"));
        assertFalse(WebUtils.isReachable(null));
    }

    @Test
    void invalidUrlsAreNormalFailures() {
        assertThrows(MalformedURLException.class, () -> WebRequest.get("nonsense").send());
        assertThrows(MalformedURLException.class, () -> WebRequest.get("ftp://example.com").send());
        assertThrows(MalformedURLException.class, () -> WebRequest.get("https://my_server.example.com").send());
        assertInstanceOf(MalformedURLException.class, assertThrows(ExecutionException.class, () -> WebRequest.get("").fetchAsync(WebResponse::readText).get()).getCause());
    }

    // ---------------------------------------- Redirects ----------------------------------------

    @Test
    void keepsLoginsAwayFromOtherServers() throws IOException {
        try (WebTestServer otherServer = new WebTestServer()) {
            otherServer.onText("/target", "other");
            this.server.onText("/target", "same");
            this.server.on("/same", exchange -> WebTestServer.redirect(exchange, 302, "target"));
            this.server.on("/other", exchange -> WebTestServer.redirect(exchange, 302, otherServer.url("/target")));
            WebRequest request = WebRequest.get(this.server.url("/same")).bearerAuth("token").apiKey("X-Key", "key").header("X-Normal", "value");
            assertEquals("same", request.fetch(WebResponse::readText));
            assertEquals("Bearer token", this.server.lastRequest().header("Authorization"));
            assertEquals("key", this.server.lastRequest().header("X-Key"));
            WebRequest otherRequest = request.copyForUrl(this.server.url("/other"));
            assertEquals("other", otherRequest.fetch(WebResponse::readText));
            assertNull(otherServer.lastRequest().header("Authorization"));
            assertNull(otherServer.lastRequest().header("X-Key"));
            assertEquals("value", otherServer.lastRequest().header("X-Normal"));
        }
    }

    @ParameterizedTest
    @CsvSource({"301, POST, GET", "302, POST, GET", "303, PUT, GET", "307, POST, POST", "308, POST, POST", "302, PUT, PUT", "303, HEAD, HEAD"})
    void redirectsUseTheRightMethod(int status, WebMethod method, String expectedMethod) throws IOException {
        this.server.onText("/target", "ok").on("/start", exchange -> WebTestServer.redirect(exchange, status, "/target"));
        WebRequest request = WebRequest.of(method, this.server.url("/start"));
        if (method != WebMethod.HEAD) request.body(WebBody.text("body"));
        request.fetch(WebResponse::readText);
        assertEquals(expectedMethod, this.server.lastRequest().method());
        boolean keepsBody = expectedMethod.equals(method.name()) && (method != WebMethod.HEAD);
        assertEquals(keepsBody ? "body" : "", this.server.lastRequest().text());
        assertEquals(keepsBody, this.server.lastRequest().header("Content-Type") != null);
    }

    @Test
    void stopsBadRedirects() throws IOException {
        this.server.on("/loop", exchange -> WebTestServer.redirect(exchange, 302, "/loop"));
        this.server.on("/file", exchange -> WebTestServer.redirect(exchange, 302, "file:///etc/passwd"));
        assertThrows(IOException.class, () -> WebUtils.readText(this.server.url("/loop")));
        assertEquals(11, this.server.requests.size());
        assertThrows(UnsafeUrlException.class, () -> WebUtils.readText(this.server.url("/file")));
        try (WebResponse response = WebRequest.get(this.server.url("/loop")).followRedirects(false).send()) {
            assertEquals(302, response.getStatusCode());
            assertEquals("/loop", response.getHeader("location"));
        }
    }

    @Test
    void canBlockLocalAddresses() {
        this.server.onText("/", "secret");
        assertThrows(UnsafeUrlException.class, () -> WebRequest.get(this.server.url("/")).blockLocalAddresses().send());
        assertThrows(UnsafeUrlException.class, () -> WebRequest.get("http://localhost/").blockLocalAddresses().send());
        assertThrows(UnsafeUrlException.class, () -> WebRequest.get("http://[::1]/").blockLocalAddresses().send());
        assertThrows(UnsafeUrlException.class, () -> WebRequest.get("http://2130706433/").blockLocalAddresses().send());
        assertTrue(this.server.requests.isEmpty());
    }

    // ---------------------------------------- Retries ----------------------------------------

    @Test
    void triesTemporaryErrorsAgain() throws IOException {
        AtomicInteger count = new AtomicInteger();
        this.server.on("/", exchange -> {
            exchange.getResponseHeaders().set("Retry-After", "0");
            WebTestServer.respond(exchange, (count.incrementAndGet() < 3) ? 503 : 200, "answer " + count.get());
        });
        assertEquals("answer 3", WebRequest.get(this.server.url("/")).retry(FAST_RETRY).fetch(WebResponse::readText));
        count.set(0);
        assertThrows(WebStatusException.class, () -> WebRequest.post(this.server.url("/")).fetch(WebResponse::readText));
        assertEquals(1, count.get(), "Sending a POST request twice could do something twice");
        count.set(0);
        assertEquals("answer 3", WebRequest.post(this.server.url("/")).retry(FAST_RETRY).body(WebBody.text("x")).fetch(WebResponse::readText));
        assertEquals("x", this.server.lastRequest().text());
    }

    @Test
    void doesNotTryPermanentErrorsAgain() {
        this.server.on("/missing", exchange -> WebTestServer.respond(exchange, 404, ""));
        this.server.on("/later", exchange -> {
            exchange.getResponseHeaders().set("Retry-After", "3600");
            WebTestServer.respond(exchange, 429, "");
        });
        assertThrows(WebStatusException.class, () -> WebRequest.get(this.server.url("/missing")).retry(FAST_RETRY).fetch(WebResponse::readText));
        assertThrows(WebStatusException.class, () -> WebRequest.get(this.server.url("/later")).retry(FAST_RETRY).fetch(WebResponse::readText));
        assertEquals(2, this.server.requests.size());
    }

    @Test
    void triesBrokenConnectionsAgain() throws IOException {
        AtomicInteger count = new AtomicInteger();
        this.server.on("/", exchange -> {
            if (count.incrementAndGet() < 3) throw new IOException("Closes the connection without an answer");
            WebTestServer.respond(exchange, 200, "ok");
        });
        assertEquals("ok", WebRequest.post(this.server.url("/")).retry(FAST_RETRY).fetch(WebResponse::readText));
        assertEquals(3, count.get());
    }

    // ---------------------------------------- Stopping ----------------------------------------

    private void addSlowHandlers() {
        this.server.on("/silent", exchange -> this.waitForTestEnd());
        this.server.on("/stalled", exchange -> {
            exchange.sendResponseHeaders(200, 0);
            exchange.getResponseBody().write('x');
            exchange.getResponseBody().flush();
            this.waitForTestEnd();
        });
        this.server.on("/endless", exchange -> {
            exchange.sendResponseHeaders(200, 0);
            while (this.testDone.getCount() > 0L) {
                exchange.getResponseBody().write(new byte[1000]);
            }
        });
    }

    private void waitForTestEnd() {
        try {
            this.testDone.await();
        } catch (InterruptedException ignored) {
            // The server closes
        }
    }

    @Test
    void timeoutsStopSlowServers() {
        this.addSlowHandlers();
        assertThrows(HttpTimeoutException.class, () -> WebUtils.readBytes(this.server.url("/silent"), WebLimits.TEXT.withResponseTimeout(SHORT)));
        assertThrows(HttpTimeoutException.class, () -> WebUtils.readBytes(this.server.url("/stalled"), WebLimits.TEXT.withReadTimeout(SHORT)));
        assertThrows(HttpTimeoutException.class, () -> WebUtils.readBytes(this.server.url("/stalled"), WebLimits.TEXT.withOverallTimeout(SHORT)));
        assertThrows(HttpTimeoutException.class, () -> WebUtils.readBytes(this.server.url("/endless"), WebLimits.TEXT.withOverallTimeout(SHORT).withMaxBytes(Long.MAX_VALUE)));
        assertEquals(4, this.server.requests.size());
    }

    @Test
    void slowReadersAreNoTimeout() throws Exception {
        this.server.on("/", exchange -> WebTestServer.respond(exchange, 200, new byte[1_000_000]));
        try (InputStream in = WebUtils.openStream(this.server.url("/"), WebLimits.GENERAL.withReadTimeout(Duration.ofMillis(50L)))) {
            assertNotNull(in.readNBytes(10));
            Thread.sleep(200L);
            assertEquals(999_990, in.readAllBytes().length);
        }
    }

    @Test
    void forgottenResponsesEndByThemselves() throws Exception {
        this.addSlowHandlers();
        WebRequest.get(this.server.url("/stalled")).limits(WebLimits.TEXT.withOverallTimeout(SHORT)).send();
        while (WebExchange.getActiveCount() > 0) {
            Thread.sleep(5L);
        }
    }

    @ParameterizedTest
    @CsvSource({"/silent", "/stalled"})
    void cancellingStopsRequests(String path) throws Exception {
        this.addSlowHandlers();
        BackgroundTask<String> task = WebRequest.get(this.server.url(path)).fetchAsync(WebResponse::readText);
        this.waitForRequests(1);
        assertTrue(task.cancel(true));
        assertThrows(CancellationException.class, task::get);
        while (WebExchange.getActiveCount() > 0) {
            Thread.sleep(5L);
        }
    }

    @ParameterizedTest
    @CsvSource({"/silent", "/stalled"})
    void interruptingStopsRequests(String path) throws Exception {
        this.addSlowHandlers();
        AtomicInteger result = new AtomicInteger();
        Thread thread = Thread.ofPlatform().start(() -> {
            assertThrows(InterruptedIOException.class, () -> WebUtils.readText(this.server.url(path)));
            result.set(Thread.currentThread().isInterrupted() ? 1 : 2);
        });
        this.waitForRequests(1);
        thread.interrupt();
        thread.join();
        assertEquals(1, result.get(), "The thread has to stay interrupted");
    }

    @ParameterizedTest
    @CsvSource({"/silent", "/stalled"})
    void progressStopsRequests(String path) throws Exception {
        this.addSlowHandlers();
        FileTaskProgress progress = new FileTaskProgress();
        BackgroundTask<String> task = WebRequest.get(this.server.url(path)).progress(progress).fetchAsync(WebResponse::readText);
        this.waitForRequests(1);
        progress.requestCancel();
        assertThrows(CancellationException.class, task::join);
    }

    @Test
    void stoppingAllRequestsStillAllowsNewOnes() throws Exception {
        this.addSlowHandlers();
        this.server.onText("/ok", "ok");
        this.server.on("/busy", exchange -> {
            exchange.getResponseHeaders().set("Retry-After", "10");
            WebTestServer.respond(exchange, 503, "");
        });
        List<BackgroundTask<String>> tasks = List.of(WebRequest.get(this.server.url("/silent")).fetchAsync(WebResponse::readText), WebRequest.get(this.server.url("/stalled")).fetchAsync(WebResponse::readText), WebRequest.get(this.server.url("/busy")).fetchAsync(WebResponse::readText));
        this.waitForRequests(3);
        WebUtils.stopAllRequests();
        for (BackgroundTask<String> task : tasks) {
            assertInstanceOf(IOException.class, assertThrows(ExecutionException.class, task::get).getCause());
        }
        assertEquals("ok", WebUtils.readText(this.server.url("/ok")));
    }

    private void waitForRequests(int count) throws InterruptedException {
        while (this.server.requests.size() < count) {
            Thread.sleep(5L);
        }
        // Gives the client a moment to get the headers of the answer
        Thread.sleep(50L);
    }

    // ---------------------------------------- File information ----------------------------------------

    @Test
    void readsFileInformation() throws IOException {
        this.server.on("/file", exchange -> {
            exchange.getResponseHeaders().set("Content-Type", "image/png");
            exchange.getResponseHeaders().set("ETag", "\"v1\"");
            exchange.getResponseHeaders().set("Accept-Ranges", "bytes");
            exchange.getResponseHeaders().set("Last-Modified", "Thu, 01 Jan 2026 00:00:10 GMT");
            WebTestServer.respond(exchange, 200, new byte[1234]);
        });
        this.server.on("/start", exchange -> WebTestServer.redirect(exchange, 302, "/file"));
        RemoteFileInfo info = RemoteFileInfo.fetch(this.server.url("/start"));
        assertEquals(this.server.url("/file"), info.url().toString());
        assertEquals(1234L, info.size());
        assertEquals("file.png", info.fileName());
        assertTrue(info.contentType().is("image/*"));
        assertTrue(info.resumable());
        assertEquals("\"v1\"", info.etag());
        assertEquals(Instant.parse("2026-01-01T00:00:10Z"), info.lastModified());
        assertEquals("HEAD", this.server.lastRequest().method());
    }

    @Test
    void fileInformationWorksWithoutHead() throws IOException {
        this.server.on("/dropped", exchange -> {
            if (exchange.getRequestMethod().equals("HEAD")) throw new IOException("Not supported");
            WebTestServer.respond(exchange, 200, new byte[5]);
        });
        this.server.on("/missing", exchange -> WebTestServer.respond(exchange, 404, ""));
        assertEquals(5L, RemoteFileInfo.fetch(this.server.url("/dropped")).size());
        assertThrows(WebStatusException.class, () -> RemoteFileInfo.fetch(this.server.url("/missing")));
    }

    // ---------------------------------------- Details ----------------------------------------

    @Test
    void triesAgainIfTheAnswerBreaks() throws IOException {
        this.server.on("/", exchange -> {
            exchange.sendResponseHeaders(200, 100L);
            exchange.getResponseBody().write(new byte[(this.server.requests.size() == 1) ? 10 : 100]);
            exchange.getResponseBody().flush();
        });
        assertEquals(100, WebRequest.get(this.server.url("/")).retry(FAST_RETRY).fetch(WebResponse::readBytes).length);
        assertEquals(2, this.server.requests.size());
    }

    @Test
    void usesLoginsInUrls() throws IOException {
        this.server.onText("/", "ok");
        String url = this.server.url("/").replace("http://", "http://me:p%40ss@");
        WebUtils.readText(url);
        assertEquals("Basic " + Base64.getEncoder().encodeToString("me:p@ss".getBytes(StandardCharsets.UTF_8)), this.server.lastRequest().header("Authorization"));
        WebRequest.get(url).bearerAuth("token").fetch(WebResponse::readText);
        assertEquals("Bearer token", this.server.lastRequest().header("Authorization"));
    }

    @Test
    void redirectsCanHaveRawUnicode() throws IOException {
        this.server.onText("/", "ok").on("/start", exchange -> WebTestServer.redirect(exchange, 302, new String("/für.zip".getBytes(StandardCharsets.UTF_8), StandardCharsets.ISO_8859_1)));
        assertEquals("ok", WebUtils.readText(this.server.url("/start")));
        assertEquals("/f%C3%BCr.zip", this.server.lastRequest().uri());
    }

    @Test
    void readsPackedAnswersWithMultipleParts() throws IOException {
        this.server.on("/", exchange -> {
            exchange.getResponseHeaders().set("Content-Encoding", "gzip");
            exchange.sendResponseHeaders(200, 0L);
            for (String part : List.of("one ", "two ", "three")) {
                exchange.getResponseBody().write(WebTestServer.gzip(part.getBytes(StandardCharsets.UTF_8)));
                exchange.getResponseBody().flush();
            }
        });
        assertEquals("one two three", WebUtils.readText(this.server.url("/")));
    }

    @Test
    void streamsKeepFailingAfterTheLimit() throws IOException {
        this.server.on("/", exchange -> {
            exchange.sendResponseHeaders(200, 0L);
            exchange.getResponseBody().write(new byte[1000]);
        });
        try (InputStream in = WebUtils.openStream(this.server.url("/"), WebLimits.TEXT.withMaxBytes(100L))) {
            assertThrows(WebSizeLimitException.class, in::readAllBytes);
            assertThrows(WebSizeLimitException.class, () -> in.read(new byte[10]));
            assertThrows(WebSizeLimitException.class, in::read);
        }
    }

    @Test
    void tellsWhenToTryAgain() {
        this.server.on("/", exchange -> {
            exchange.getResponseHeaders().set("Retry-After", "120");
            WebTestServer.respond(exchange, 429, "slow down");
        });
        WebStatusException failure = assertThrows(WebStatusException.class, () -> WebUtils.readText(this.server.url("/")));
        assertTrue(failure.isTemporary());
        assertEquals(Duration.ofSeconds(120L), failure.getRetryDelay());
        assertEquals(1, this.server.requests.size());
    }

    @Test
    void checksHeadersOfUsers() {
        assertTrue(WebRequest.isHeaderAllowed("X-Name", "value"));
        assertFalse(WebRequest.isHeaderAllowed("Host", "example.com"));
        assertFalse(WebRequest.isHeaderAllowed("X Name", "value"));
        // Java would send this as "f?r"
        assertFalse(WebRequest.isHeaderAllowed("X-Name", "für"));
    }

    @Test
    void closesFilesOfAbortedUploads(@TempDir Path directory) throws IOException {
        Path file = Files.write(directory.resolve("file.bin"), new byte[10]);
        List<Closeable> resources = new ArrayList<>();
        WebBody.publishFile(file, resources::add).subscribe(new Flow.Subscriber<>() {

            @Override
            public void onSubscribe(Flow.Subscription subscription) {
                subscription.cancel();
            }

            @Override
            public void onNext(ByteBuffer data) {
            }

            @Override
            public void onError(Throwable failure) {
            }

            @Override
            public void onComplete() {
            }

        });
        assertEquals(1, resources.size());
        resources.getFirst().close();
        assertThrows(IOException.class, () -> ((InputStream) resources.getFirst()).read());
        assertThrows(NoSuchFileException.class, () -> WebBody.publishFile(directory.resolve("missing"), resources::add));
    }

}
