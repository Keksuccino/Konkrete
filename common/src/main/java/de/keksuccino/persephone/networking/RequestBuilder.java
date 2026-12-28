package de.keksuccino.persephone.networking;

import org.jetbrains.annotations.NotNull;
import java.time.Duration;
import java.util.Objects;

/**
 * Registers a request, see {@link PacketChannel#request(String, Class, Class)}.
 */
public final class RequestBuilder<Q, A> {

    private static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(5L);
    private static final int DEFAULT_MAX_PER_SECOND = 200;

    private final PacketChannel channel;
    private final String name;
    private PacketCodec<Q> requestCodec;
    private PacketCodec<A> answerCodec;
    private Duration timeout = DEFAULT_TIMEOUT;
    private int maxPerSecond = DEFAULT_MAX_PER_SECOND;

    RequestBuilder(@NotNull PacketChannel channel, @NotNull String name, @NotNull Class<Q> requestClass, @NotNull Class<A> answerClass) {
        this.channel = channel;
        this.name = Objects.requireNonNull(name);
        this.requestCodec = PacketCodec.json(requestClass);
        this.answerCodec = PacketCodec.json(answerClass);
    }

    @NotNull
    public RequestBuilder<Q, A> codecs(@NotNull PacketCodec<Q> requestCodec, @NotNull PacketCodec<A> answerCodec) {
        this.requestCodec = Objects.requireNonNull(requestCodec);
        this.answerCodec = Objects.requireNonNull(answerCodec);
        return this;
    }

    /**
     * How long the client waits for the answer. 5 seconds by default.
     */
    @NotNull
    public RequestBuilder<Q, A> timeout(@NotNull Duration timeout) {
        if (timeout.isNegative() || timeout.isZero()) throw new IllegalArgumentException("The timeout has to be positive: " + timeout);
        this.timeout = timeout;
        return this;
    }

    /**
     * The server ignores requests of a player that sends more of them than this, so they run into their timeout. 200 by default. Use less if the answer is a lot of work for the server.
     */
    @NotNull
    public RequestBuilder<Q, A> maxPerSecond(int maxPerSecond) {
        if (maxPerSecond <= 0) throw new IllegalArgumentException("The limit has to be positive: " + maxPerSecond);
        this.maxPerSecond = maxPerSecond;
        return this;
    }

    /**
     * @throws IllegalStateException If the game already finished loading.
     */
    @NotNull
    public RequestType<Q, A> register(@NotNull RequestHandler<Q, A> handler) {
        RequestType<Q, A> type = new RequestType<>(this.channel, this.name, this.requestCodec, this.answerCodec, this.timeout, handler);
        type.register(this.maxPerSecond);
        return type;
    }

}
