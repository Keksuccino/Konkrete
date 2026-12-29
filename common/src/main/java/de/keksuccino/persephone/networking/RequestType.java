package de.keksuccino.persephone.networking;

import de.keksuccino.persephone.networking.wire.WireLimits;
import net.minecraft.network.Connection;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.NotNull;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/**
 * A question that clients can ask the server, see {@link PacketChannel#request(String, Class, Class)}.
 */
public final class RequestType<Q, A> {

    private static final int MAX_ID_LENGTH = String.valueOf(Integer.MAX_VALUE).length();

    private final PacketChannel channel;
    private final String name;
    private final PacketCodec<Q> requestCodec;
    private final PacketCodec<A> answerCodec;
    private final long timeoutNanos;
    private final RequestHandler<Q, A> handler;

    RequestType(@NotNull PacketChannel channel, @NotNull String name, @NotNull PacketCodec<Q> requestCodec, @NotNull PacketCodec<A> answerCodec, @NotNull Duration timeout, @NotNull RequestHandler<Q, A> handler) {
        this.channel = channel;
        this.name = name;
        this.requestCodec = requestCodec;
        this.answerCodec = answerCodec;
        this.timeoutNanos = timeout.toNanos();
        this.handler = Objects.requireNonNull(handler);
    }

    void register(int maxPerSecond) {
        this.channel.checkRegistration(this.name);
        this.channel.getServerbound().register(this.name, maxPerSecond, this::receiveRequest);
        this.channel.getClientbound().register(this.name, 0, this::receiveAnswer);
    }

    /**
     * Asks the server the client is connected to, also in singleplayer. Can get called in every thread.
     *
     * <pre>{@code
     * // BALANCE is what RequestBuilder.register returned
     * BALANCE.send(new BalanceRequest()).whenCompleteAsync((answer, error) -> {
     *     if (error == null) showBalance(answer.balance());
     *     else showError();
     * }, ClientExecutor.INSTANCE);
     * }</pre>
     *
     * <p><b>Never wait for the answer in the main thread</b> with {@code join()} or {@code get()}. The answer and the timeout both need that thread, so the game would freeze forever.</p>
     *
     * <p>Always handle failures too, because most of them don't even show up in the log.</p>
     *
     * @return Completes in the main thread of the client when the answer arrives. Fails with a {@link PacketRequestException} if there is no answer, at the latest after the timeout, which is 5
     *         seconds by default. If the request can't get sent, for example because the server doesn't have the mod, the returned future already failed. Callbacks then run right away in the thread
     *         that adds them, so use methods like {@code whenCompleteAsync} with {@link de.keksuccino.persephone.threading.ClientExecutor#INSTANCE} if they need the main thread.
     */
    @NotNull
    public CompletableFuture<A> send(@NotNull Q request) {
        ChannelSession session = this.channel.getNetwork().getServerSession(this.channel);
        if ((session == null) || !session.isReady()) return this.failed(PacketRequestException.Reason.NOT_SENT);
        CompletableFuture<A> future = new CompletableFuture<>();
        int id = session.getRequests().add(this, future, session.now() + this.timeoutNanos);
        if (id == PendingRequests.FULL) return this.failed(PacketRequestException.Reason.TOO_MANY_REQUESTS);
        PacketSendResult result = OutgoingPacket.encode(this.channel, this.name, idPrefix(id), this.requestCodec, request, this.channel.getMaxBytesFromClients()).sendTo(session);
        if (!result.isSent()) {
            session.getRequests().remove(this, id);
            return this.failed(PacketRequestException.Reason.NOT_SENT);
        }
        return future;
    }

    @NotNull
    private CompletableFuture<A> failed(@NotNull PacketRequestException.Reason reason) {
        return CompletableFuture.failedFuture(new PacketRequestException(this.name, reason));
    }

    private void receiveRequest(@NotNull String message, @NotNull ServerPlayer player, @NotNull ChannelSession session) throws Exception {
        int id = parseId(message);
        A answer = null;
        try {
            answer = this.handler.answer(this.requestCodec.decode(message.substring(message.indexOf(PacketChannel.NAME_SEPARATOR) + 1)), player);
        } finally {
            // The client also has to know if there is no answer or if something failed, otherwise it would wait until the timeout
            if (answer == null) OutgoingPacket.text(this.channel, this.name, idPrefix(id), WireLimits.MAX_MESSAGE_BYTES).sendTo(session);
        }
        if (answer == null) return;
        PacketSendResult result = OutgoingPacket.encode(this.channel, this.name, idPrefix(id), this.answerCodec, answer, WireLimits.MAX_MESSAGE_BYTES).sendTo(session);
        if (!result.isSent()) OutgoingPacket.text(this.channel, this.name, idPrefix(id), WireLimits.MAX_MESSAGE_BYTES).sendTo(session);
    }

    private void receiveAnswer(@NotNull String message, @NotNull Connection connection, @NotNull ChannelSession session) throws Exception {
        CompletableFuture<A> future = session.getRequests().remove(this, parseId(message));
        if (future == null) return;
        String data = message.substring(message.indexOf(PacketChannel.NAME_SEPARATOR) + 1);
        if (data.isEmpty()) {
            future.completeExceptionally(new PacketRequestException(this.name, PacketRequestException.Reason.NO_ANSWER));
            return;
        }
        A answer;
        try {
            answer = this.answerCodec.decode(data);
        } catch (Exception | LinkageError | StackOverflowError ex) {
            future.completeExceptionally(new PacketRequestException(this.name, PacketRequestException.Reason.NO_ANSWER));
            throw ex;
        }
        future.complete(answer);
    }

    /**
     * Requests and answers are the ID of the request, a colon and the data. Answers without data mean that there is no answer.
     */
    @NotNull
    private static String idPrefix(int id) {
        return id + String.valueOf(PacketChannel.NAME_SEPARATOR);
    }

    private static int parseId(@NotNull String message) {
        int end = message.indexOf(PacketChannel.NAME_SEPARATOR);
        if ((end < 1) || (end > MAX_ID_LENGTH)) throw new IllegalArgumentException("The request has no valid ID");
        return Integer.parseInt(message, 0, end, 10);
    }

    @NotNull
    public String getName() {
        return this.name;
    }

}
