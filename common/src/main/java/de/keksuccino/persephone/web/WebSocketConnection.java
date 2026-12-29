package de.keksuccino.persephone.web;

import de.keksuccino.persephone.threading.ClientExecutor;
import org.jetbrains.annotations.NotNull;
import java.net.MalformedURLException;
import java.net.URI;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * A connection to a server that stays open, so both sides can send messages at any time. Comes back by itself if it gets lost. For normal requests, use {@link WebRequest}.
 *
 * <pre>{@code
 * // Keep it in a field, so it can get closed later
 * this.connection = WebSocketConnection.builder("wss://example.com/socket", listener).bearerAuth(token).connect();
 * this.connection.sendText("Hello!");
 *
 * // As soon as nobody needs it anymore
 * this.connection.close();
 * }</pre>
 *
 * <ul>
 *     <li><b>Always close the connection when nobody needs it anymore</b>, for example when the player leaves the world. Otherwise, it stays open and always comes back, until the game exits or the
 *     server doesn't want it anymore.</li>
 *     <li>Nothing here blocks, so it is safe in the main thread. The {@link WebSocketListener} runs in background threads, except if {@link Builder#executor(Executor)} changes that.</li>
 *     <li>Messages that get sent while there is no connection wait until it is back, but not forever, see {@link Builder#queueLimits(int, long, Duration)}.</li>
 *     <li>If the connection gets lost while sending a message, it gets sent again. In rare cases, the server gets it twice, or messages get lost that got sent right before anyone noticed that the
 *     connection is gone. Let the server answer to everything that is really important.</li>
 *     <li>If the listener is slower than the server, the server has to wait, so messages never fill the memory.</li>
 * </ul>
 */
public final class WebSocketConnection implements AutoCloseable {

    /** The connection isn't needed anymore. */
    public static final int NORMAL_CLOSURE = 1000;
    /** The game or server is closing. */
    public static final int GOING_AWAY = 1001;

    private static final Executor BACKGROUND_EXECUTOR = task -> Thread.ofVirtual().name("Persephone-WebSocketListener").start(task);

    private final URI url;
    private final WebSocketWorker worker;

    private WebSocketConnection(@NotNull URI url, @NotNull Builder options) {
        this.url = url;
        this.worker = new WebSocketWorker(this, url, options);
    }

    /**
     * Creates the settings of a connection. Nothing happens before {@link Builder#connect()} gets called.
     *
     * @param url A {@code wss://} or {@code ws://} URL. Also accepts {@code https://} and {@code http://}, and URLs without a scheme, which get treated as {@code wss://}.
     * @param listener Gets all messages of the server, and gets told if the connection opens, closes or gets lost.
     */
    @NotNull
    public static Builder builder(@NotNull String url, @NotNull WebSocketListener listener) {
        return new Builder(url, listener);
    }

    @NotNull
    public State getState() {
        return this.worker.getState();
    }

    /**
     * @return The complete URL of the server.
     */
    @NotNull
    public URI getUrl() {
        return this.url;
    }

    /**
     * @return The one of the {@link Builder#subprotocols(String, String...)} that the server chose, or an empty text if there is none.
     */
    @NotNull
    public String getSubprotocol() {
        return this.worker.getSubprotocol();
    }

    /**
     * Sends a text message in the background. If there is no connection right now, the message waits until it is back, see {@link Builder#queueLimits(int, long, Duration)}.
     *
     * <p>It's fine to ignore the returned future, but then, nobody finds out about messages that don't get sent. It fails in these cases:</p>
     * <ul>
     *     <li>There are too many waiting messages, the message is too big, or there was no connection for too long.</li>
     *     <li>The connection is closed.</li>
     *     <li>The text is broken, because it only has a half of an emoji or similar character.</li>
     * </ul>
     *
     * @return Completes in a background thread when the message got sent, which doesn't mean that the server got it. Use methods like {@code thenRunAsync} with
     * {@link de.keksuccino.persephone.threading.ClientExecutor#INSTANCE} to continue in the main thread.
     */
    @NotNull
    public CompletableFuture<Void> sendText(@NotNull String text) {
        // Java closes the connection because of such texts, and it would send them again after coming back
        if (!StandardCharsets.UTF_8.newEncoder().canEncode(text)) return CompletableFuture.failedFuture(new CharacterCodingException());
        return this.worker.send(WebSocketQueue.Message.text(text));
    }

    /**
     * Sends a message with any data in the background. Copies the data, so the array can get changed right after this. Everything else works like in {@link #sendText(String)}, including the
     * returned future.
     */
    @NotNull
    public CompletableFuture<Void> sendBinary(byte @NotNull [] data) {
        return this.worker.send(WebSocketQueue.Message.binary(data.clone()));
    }

    /**
     * Closes the connection for good, after sending all waiting messages. Doesn't block. If there is no connection right now, it only comes back for these messages.
     * {@link WebSocketListener#onClosed} gets called when it is done.
     *
     * @see #closeNow()
     */
    @Override
    public void close() {
        this.close(NORMAL_CLOSURE, "");
    }

    /**
     * Closes the connection for good like {@link #close()}, but tells the server a reason.
     *
     * @param statusCode {@link #NORMAL_CLOSURE}, {@link #GOING_AWAY} or an own code between 3000 and 4999.
     * @param reason A short text for the server. Everything after 123 bytes gets cut off, because the protocol doesn't allow more.
     * @throws IllegalArgumentException If this is another status code.
     */
    public void close(int statusCode, @NotNull String reason) {
        if ((statusCode != NORMAL_CLOSURE) && (statusCode != GOING_AWAY) && ((statusCode < 3000) || (statusCode > 4999))) throw new IllegalArgumentException("Clients can't use this status code: " + statusCode);
        this.worker.close(statusCode, reason);
    }

    /**
     * Closes the connection for good and never waits for the server or for a lost connection to come back. Everything that didn't get sent until then gets dropped, and its futures fail. If there is a
     * fast connection, waiting messages can still get sent and the server can still get told about closing. Use {@link #close()} if they have to arrive.
     */
    public void closeNow() {
        this.close();
        this.worker.stop();
    }

    public enum State {

        CONNECTING,
        OPEN,
        /** The connection got lost and waits before it tries to come back. */
        WAITING,
        /** The connection never comes back. */
        CLOSED

    }

    public static final class Builder {

        private final String url;
        final WebSocketListener listener;
        final List<Map.Entry<String, String>> headers = new ArrayList<>();
        List<String> subprotocols = List.of();
        Executor executor = BACKGROUND_EXECUTOR;
        boolean alwaysReconnects = false;
        WebRetry reconnect = new WebRetry(Integer.MAX_VALUE, Duration.ofSeconds(1L), Duration.ofMinutes(1L));
        Duration pingInterval = Duration.ofSeconds(20L);
        Duration pingTimeout = Duration.ofSeconds(20L);
        int maxMessageSize = 1024 * 1024;
        int maxQueuedMessages = 1024;
        long maxQueuedBytes = 4L * 1024L * 1024L;
        Duration maxQueueTime = Duration.ofSeconds(30L);
        boolean blocksLocalAddresses = false;

        private Builder(@NotNull String url, @NotNull WebSocketListener listener) {
            this.url = Objects.requireNonNull(url);
            this.listener = Objects.requireNonNull(listener);
        }

        /**
         * Adds a header to the request that opens the connection.
         *
         * @throws IllegalArgumentException If the name or value isn't allowed, see {@link WebRequest#isHeaderAllowed(String, String)}, or if the name starts with {@code Sec-WebSocket-}.
         */
        @NotNull
        public Builder header(@NotNull String name, @NotNull String value) {
            WebRequest.requireValidHeader(name, value);
            if (name.regionMatches(true, 0, "Sec-WebSocket-", 0, "Sec-WebSocket-".length())) throw new IllegalArgumentException("This header gets set automatically: " + name);
            this.headers.add(Map.entry(name, value));
            return this;
        }

        /**
         * Logs in with a token.
         */
        @NotNull
        public Builder bearerAuth(@NotNull String token) {
            return this.header("Authorization", "Bearer " + token);
        }

        /**
         * What kind of messages both sides want to send. Only needed for servers that ask for it.
         *
         * @param preferred The one that fits the best.
         * @param others The server can also choose one of these.
         * @see WebSocketConnection#getSubprotocol()
         */
        @NotNull
        public Builder subprotocols(@NotNull String preferred, @NotNull String... others) {
            List<String> all = new ArrayList<>(List.of(others));
            all.addFirst(Objects.requireNonNull(preferred));
            this.subprotocols = all;
            return this;
        }

        /**
         * Decides in which thread the listener runs. By default, it runs in background threads. Use {@link ClientExecutor#INSTANCE} to run it in the main thread, which is needed for listeners that
         * change something in the game, like a screen. The listener never has to handle two events at the same time.
         */
        @NotNull
        public Builder executor(@NotNull Executor executor) {
            this.executor = Objects.requireNonNull(executor);
            return this;
        }

        /**
         * How often and how fast the connection tries to come back. By default, it never gives up, and waits between 1 second and 1 minute. It doesn't try that if the server closes the connection
         * normally or doesn't accept it, for example because of a wrong login. Use {@link #alwaysReconnect()} to change that.
         *
         * @param reconnect {@link WebRetry#NONE} to never come back.
         */
        @NotNull
        public Builder reconnect(@NotNull WebRetry reconnect) {
            this.reconnect = Objects.requireNonNull(reconnect);
            return this;
        }

        /**
         * Also comes back if the server closed the connection normally or didn't accept it.
         */
        @NotNull
        public Builder alwaysReconnect() {
            this.alwaysReconnects = true;
            return this;
        }

        /**
         * How to find out if the server is still there while nobody sends anything. This also stops routers and proxies from closing unused connections.
         *
         * @param interval How often to ask the server. 20 seconds by default.
         * @param timeout How long the server can take to answer. 20 seconds by default.
         */
        @NotNull
        public Builder heartbeat(@NotNull Duration interval, @NotNull Duration timeout) {
            if (!interval.isPositive() || !timeout.isPositive()) throw new IllegalArgumentException("The interval and timeout have to be longer than 0");
            this.pingInterval = interval;
            this.pingTimeout = timeout;
            return this;
        }

        /**
         * If the server sends something bigger, the connection gets closed and {@link WebSocketListener#onFailure} gets called. Like after every failure, it comes back then, see
         * {@link #reconnect(WebRetry)}. 1 MB by default.
         *
         * @param maxMessageSize The number of characters for text, or the number of bytes for everything else.
         */
        @NotNull
        public Builder maxMessageSize(int maxMessageSize) {
            this.maxMessageSize = Math.max(0, maxMessageSize);
            return this;
        }

        /**
         * Limits the messages that wait to get sent, for example because there is no connection right now. 1024 messages, 4 MB and 30 seconds by default. If a message doesn't get sent because of
         * that, its future fails.
         *
         * @param maxMessages How many messages can wait at the same time. New ones get rejected if there are too many.
         * @param maxBytes How big all waiting messages together can be. New ones get rejected if there is no space for them. Every single message also has to fit, even if there is a connection.
         * Every character of a text counts as 3 bytes, so with 4 MB, a text can have about 1.4 million characters.
         * @param maxTime How long a message can wait before it gets dropped.
         */
        @NotNull
        public Builder queueLimits(int maxMessages, long maxBytes, @NotNull Duration maxTime) {
            this.maxQueuedMessages = maxMessages;
            this.maxQueuedBytes = maxBytes;
            this.maxQueueTime = Objects.requireNonNull(maxTime);
            return this;
        }

        /**
         * Blocks URLs that lead to the computer or network of the user. Always use this for URLs that come from other players, servers or downloaded content. {@link WebSocketListener#onFailure}
         * gets an {@link UnsafeUrlException} then, and the connection never opens.
         */
        @NotNull
        public Builder blockLocalAddresses() {
            this.blocksLocalAddresses = true;
            return this;
        }

        /**
         * Starts connecting in the background. Don't change or use the builder again after this.
         *
         * @throws MalformedURLException If the URL isn't valid. All other failures go to the listener.
         */
        @NotNull
        public WebSocketConnection connect() throws MalformedURLException {
            URI parsedUrl = WebUrls.parseWebSocketUrl(this.url);
            if ((parsedUrl == null) || (parsedUrl.getHost() == null)) throw new MalformedURLException("Not a valid WebSocket URL: " + WebUrls.hideSecrets(this.url));
            if (this.headers.stream().noneMatch(header -> header.getKey().equalsIgnoreCase("User-Agent"))) this.header("User-Agent", WebRequest.getDefaultUserAgent());
            WebSocketConnection connection = new WebSocketConnection(UrlBuilder.of(parsedUrl).fragment(null).build(), this);
            connection.worker.start();
            return connection;
        }

    }

}
