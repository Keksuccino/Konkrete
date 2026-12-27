package de.keksuccino.persephone.web;

import de.keksuccino.persephone.web.WebSocketConnection.State;
import de.keksuccino.persephone.web.WebSocketTestServer.Client;
import de.keksuccino.persephone.web.WebSocketTestServer.Frame;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import java.io.IOException;
import java.net.MalformedURLException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Timeout(20)
class WebSocketConnectionTest {

    private static final WebRetry FAST_RECONNECT = new WebRetry(1000, Duration.ofMillis(5L), Duration.ofMillis(10L));

    private WebSocketTestServer server;
    private final Events events = new Events();

    @BeforeEach
    void start() throws IOException {
        this.server = new WebSocketTestServer();
    }

    @AfterEach
    void stop() throws IOException {
        this.server.close();
    }

    private WebSocketConnection.Builder builder() {
        return WebSocketConnection.builder(this.server.url(), this.events).reconnect(FAST_RECONNECT);
    }

    private static Frame nextFrame(Client client, int type) throws InterruptedException {
        Frame frame;
        do {
            frame = client.frames.take();
        } while (frame.type() != type);
        return frame;
    }

    @Test
    void sendsAndReceivesMessages() throws Exception {
        WebSocketConnection connection = this.builder().bearerAuth("token").connect();
        // Doesn't have to wait until the connection is there
        CompletableFuture<Void> sent = connection.sendText("Grüße 😀");
        connection.sendBinary(new byte[] {1, 2, 3});
        Client client = this.server.clients.take();
        assertEquals("Bearer token", client.headers.get("Authorization"));
        assertTrue(client.headers.get("User-Agent").startsWith("Persephone/"));
        assertEquals("open", this.events.take());
        sent.get();
        assertEquals("Grüße 😀", nextFrame(client, WebSocketTestServer.TEXT).text());
        assertArrayEquals(new byte[] {1, 2, 3}, nextFrame(client, WebSocketTestServer.BINARY).data());
        assertEquals(State.OPEN, connection.getState());
        byte[] text = "😀 answer".getBytes(StandardCharsets.UTF_8);
        // Splits the emoji in the middle
        client.send(WebSocketTestServer.TEXT, false, Arrays.copyOfRange(text, 0, 2));
        client.send(0, true, Arrays.copyOfRange(text, 2, text.length));
        client.send(WebSocketTestServer.BINARY, true, new byte[200_000]);
        assertEquals("text 😀 answer", this.events.take());
        assertEquals("binary 200000", this.events.take());
        connection.close();
        assertEquals(1000, nextFrame(client, WebSocketTestServer.CLOSE).closeCode());
        client.sendClose(1000, "");
        assertEquals("closed 1000  false", this.events.take());
        assertEquals(State.CLOSED, connection.getState());
        assertThrows(ExecutionException.class, () -> connection.sendText("late").get());
    }

    @Test
    void sendsEverythingBeforeClosing() throws Exception {
        WebSocketConnection connection = this.builder().connect();
        Client client = this.server.clients.take();
        this.events.take();
        for (int i = 0; i < 100; i++) {
            connection.sendText("message " + i);
        }
        connection.close(4001, "bye");
        for (int i = 0; i < 100; i++) {
            assertEquals("message " + i, client.frames.take().text());
        }
        assertEquals(4001, client.frames.take().closeCode());
    }

    @Test
    void comesBackAndKeepsMessages() throws Exception {
        WebSocketConnection connection = this.builder().connect();
        this.server.clients.take().drop();
        assertEquals("open", this.events.take());
        assertEquals("failure true", this.events.take());
        connection.sendText("still here");
        Client client = this.server.clients.take();
        assertEquals("open", this.events.take());
        assertEquals("still here", nextFrame(client, WebSocketTestServer.TEXT).text());
        client.sendClose(1012, "restart");
        assertEquals("closed 1012 restart true", this.events.take());
        this.server.clients.take();
        assertEquals("open", this.events.take());
        connection.close();
    }

    @Test
    void givesUpIfTheServerDoesNotWantIt() throws Exception {
        this.server.status = 503;
        WebSocketConnection connection = this.builder().connect();
        assertEquals("failure true", this.events.take());
        this.server.status = 401;
        String event;
        do {
            event = this.events.take();
        } while (event.equals("failure true"));
        assertEquals("failure false", event);
        assertEquals(State.CLOSED, connection.getState());
        this.server.status = 101;
        this.server.clients.clear();
        this.builder().connect();
        assertEquals("open", this.events.take());
        this.server.clients.take().sendClose(1000, "done");
        assertEquals("closed 1000 done false", this.events.take());
    }

    @Test
    void closingWorksWithoutAConnection() throws Exception {
        int port = this.server.port();
        this.server.close();
        WebSocketConnection connection = this.builder().reconnect(new WebRetry(1000, Duration.ofHours(1L), Duration.ofHours(1L))).connect();
        CompletableFuture<Void> message = connection.sendText("never arrives");
        assertEquals("failure true", this.events.take());
        assertEquals(State.WAITING, connection.getState());
        connection.closeNow();
        assertEquals("closed 1000  false", this.events.take());
        assertThrows(ExecutionException.class, message::get);
        this.server = new WebSocketTestServer(port);
        assertNull(this.server.clients.poll());
    }

    @Test
    void messagesDoNotWaitForever() throws Exception {
        this.server.status = 503;
        WebSocketConnection connection = this.builder().reconnect(new WebRetry(1000, Duration.ofHours(1L), Duration.ofHours(1L))).queueLimits(2, 100L, Duration.ofMillis(100L)).connect();
        CompletableFuture<Void> message = connection.sendText("first");
        assertThrows(ExecutionException.class, () -> connection.sendText("x".repeat(100)).get());
        connection.sendText("second");
        assertTrue(connection.sendText("third").isCompletedExceptionally());
        assertFalse(message.isDone());
        assertThrows(ExecutionException.class, message::get);
        assertFalse(connection.sendText("fourth").isDone());
        connection.close();
    }

    @Test
    void noticesDeadServers() throws Exception {
        WebSocketConnection connection = this.builder().heartbeat(Duration.ofMillis(20L), Duration.ofMillis(100L)).connect();
        Client client = this.server.clients.take();
        assertEquals("open", this.events.take());
        // Survives as long as the server answers
        Thread.sleep(300L);
        assertEquals(State.OPEN, connection.getState());
        nextFrame(client, WebSocketTestServer.PING);
        this.server.answersPings = false;
        assertEquals("failure true", this.events.take());
        connection.close();
    }

    @Test
    void rejectsHugeMessages() throws Exception {
        this.builder().reconnect(WebRetry.NONE).maxMessageSize(10).connect();
        Client client = this.server.clients.take();
        assertEquals("open", this.events.take());
        client.sendText("0123456789");
        assertEquals("text 0123456789", this.events.take());
        client.send(WebSocketTestServer.TEXT, false, new byte[] {'a', 'b', 'c', 'd', 'e', 'f'});
        client.send(0, false, new byte[] {'a', 'b', 'c', 'd', 'e', 'f'});
        assertEquals("failure false", this.events.take());
        assertEquals(1008, nextFrame(client, WebSocketTestServer.CLOSE).closeCode());
    }

    @Test
    void slowListenersDoNotLoseMessages() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger running = new AtomicInteger();
        AtomicInteger maxRunning = new AtomicInteger();
        BlockingQueue<String> received = new LinkedBlockingQueue<>();
        WebSocketConnection connection = WebSocketConnection.builder(this.server.url(), new WebSocketListener() {

            @Override
            public void onText(@NotNull WebSocketConnection connection, @NotNull String text) {
                maxRunning.accumulateAndGet(running.incrementAndGet(), Math::max);
                try {
                    release.await();
                } catch (InterruptedException ignored) {
                    // Can't happen here
                }
                received.add(text);
                running.decrementAndGet();
            }

        }).executor(task -> Thread.ofVirtual().start(task)).heartbeat(Duration.ofMillis(20L), Duration.ofMillis(20L)).connect();
        Client client = this.server.clients.take();
        for (int i = 0; i < 1000; i++) {
            client.sendText("message " + i);
        }
        // The server also can't answer pings in this time, which must not count as lost connection
        Thread.sleep(200L);
        assertEquals(State.OPEN, connection.getState());
        release.countDown();
        for (int i = 0; i < 1000; i++) {
            assertEquals("message " + i, received.take());
        }
        assertEquals(1, maxRunning.get());
        connection.close();
    }

    @Test
    void checksTheUrl() {
        assertThrows(MalformedURLException.class, () -> WebSocketConnection.builder("nonsense", this.events).connect());
        assertThrows(IllegalArgumentException.class, () -> this.builder().header("X", "\n"));
    }

    @Test
    void canBlockLocalAddresses() throws Exception {
        this.builder().blockLocalAddresses().connect();
        assertEquals("failure false", this.events.take());
        assertNull(this.server.clients.poll());
    }

    /**
     * Turns everything that happens into short texts.
     */
    private static final class Events implements WebSocketListener {

        private final BlockingQueue<String> events = new LinkedBlockingQueue<>();

        private String take() throws InterruptedException {
            return this.events.take();
        }

        @Override
        public void onOpen(@NotNull WebSocketConnection connection) {
            this.events.add("open");
        }

        @Override
        public void onText(@NotNull WebSocketConnection connection, @NotNull String text) {
            this.events.add("text " + text);
        }

        @Override
        public void onBinary(@NotNull WebSocketConnection connection, byte @NotNull [] data) {
            this.events.add("binary " + data.length);
        }

        @Override
        public void onClosed(@NotNull WebSocketConnection connection, int statusCode, @NotNull String reason, boolean reconnects) {
            this.events.add("closed " + statusCode + " " + reason + " " + reconnects);
        }

        @Override
        public void onFailure(@NotNull WebSocketConnection connection, @NotNull Throwable failure, boolean reconnects) {
            this.events.add("failure " + reconnects);
        }

    }

    @Test
    void closingRightAwayStillSendsMessages() throws Exception {
        this.server.status = 503;
        try (WebSocketConnection connection = this.builder().connect()) {
            connection.sendText("first");
            connection.sendText("second");
        }
        assertEquals("failure true", this.events.take());
        this.server.status = 101;
        // The first ones are the connections that the server didn't accept
        Client client = null;
        Frame firstFrame = null;
        while (firstFrame == null) {
            client = this.server.clients.take();
            firstFrame = client.frames.poll(100L, TimeUnit.MILLISECONDS);
        }
        assertEquals("first", firstFrame.text());
        assertEquals("second", nextFrame(client, WebSocketTestServer.TEXT).text());
        assertEquals(1000, nextFrame(client, WebSocketTestServer.CLOSE).closeCode());
    }

    @Test
    void closingWithoutMessagesNeverWaits() throws Exception {
        this.server.status = 503;
        WebSocketConnection connection = this.builder().reconnect(new WebRetry(1000, Duration.ofHours(1L), Duration.ofHours(1L))).connect();
        assertEquals("failure true", this.events.take());
        connection.close();
        assertEquals("closed 1000  false", this.events.take());
        assertEquals(State.CLOSED, connection.getState());
    }

    @Test
    void brokenTextsDoNotBreakTheConnection() throws Exception {
        WebSocketConnection connection = this.builder().connect();
        Client client = this.server.clients.take();
        assertThrows(ExecutionException.class, () -> connection.sendText("half of an emoji: \uD83D").get());
        connection.sendText("fine");
        assertEquals("fine", nextFrame(client, WebSocketTestServer.TEXT).text());
        assertEquals("open", this.events.take());
        connection.close();
        assertEquals(1000, nextFrame(client, WebSocketTestServer.CLOSE).closeCode());
    }

    @Test
    void canAlwaysComeBack() throws Exception {
        WebSocketConnection connection = this.builder().alwaysReconnect().connect();
        this.server.clients.take().sendClose(1000, "restart");
        assertEquals("open", this.events.take());
        assertEquals("closed 1000 restart true", this.events.take());
        assertEquals("open", this.events.take());
        connection.closeNow();
    }

    @Test
    void agreesOnASubprotocol() throws Exception {
        this.server.subprotocol = "chat.v1";
        WebSocketConnection connection = this.builder().subprotocols("chat.v2", "chat.v1").connect();
        assertEquals("open", this.events.take());
        assertEquals("chat.v1", connection.getSubprotocol());
        assertEquals("chat.v2, chat.v1", this.server.clients.take().headers.get("Sec-WebSocket-Protocol"));
        assertThrows(IllegalArgumentException.class, () -> this.builder().header("Sec-WebSocket-Protocol", "chat"));
        connection.closeNow();
    }

    @Test
    void listenersCanWaitForMessages() throws Exception {
        CompletableFuture<Boolean> sent = new CompletableFuture<>();
        WebSocketConnection connection = WebSocketConnection.builder(this.server.url(), new WebSocketListener() {

            @Override
            public void onOpen(@NotNull WebSocketConnection connection) {
                try {
                    connection.sendText("hello").get(5L, TimeUnit.SECONDS);
                    sent.complete(true);
                } catch (Exception ex) {
                    sent.completeExceptionally(ex);
                }
            }

        }).connect();
        assertTrue(sent.get());
        connection.closeNow();
    }

}
