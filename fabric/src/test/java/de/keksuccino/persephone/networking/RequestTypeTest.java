package de.keksuccino.persephone.networking;

import org.junit.jupiter.api.Test;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;

class RequestTypeTest {

    private final AtomicReference<RequestHandler<Question, Answer>> handler = new AtomicReference<>((request, player) -> new Answer(request.number() * 2));
    private final TestConnection connection = new TestConnection(PacketChannel.builder("test"), PacketChannel.builder("test"));
    private final RequestType<Question, Answer> request = this.register(this.connection.client);
    private final RequestType<Question, Answer> otherRequest = this.connection.client.request("other", Question.class, Answer.class).register((request, player) -> null);

    RequestTypeTest() {
        this.register(this.connection.server);
    }

    @Test
    void everyRequestGetsItsOwnAnswer() {
        this.join();
        CompletableFuture<Answer> first = this.request.send(new Question(1));
        CompletableFuture<Answer> second = this.request.send(new Question(2));
        assertFalse(first.isDone());
        this.connection.deliver();
        assertEquals(new Answer(2), first.join());
        assertEquals(new Answer(4), second.join());
    }

    @Test
    void largeAnswersWork() {
        this.handler.set((request, player) -> new Answer(request.number(), "x".repeat(100_000)));
        this.join();
        CompletableFuture<Answer> answer = this.request.send(new Question(1));
        this.connection.deliver();
        assertEquals(100_000, answer.join().text().length());
    }

    @Test
    void requestsWithoutAnswerFailRightAway() {
        this.join();
        this.handler.set((request, player) -> null);
        this.assertFailsAfterDelivery(PacketRequestException.Reason.NO_ANSWER);
        this.handler.set((request, player) -> {
            throw new IllegalStateException("Test");
        });
        this.assertFailsAfterDelivery(PacketRequestException.Reason.NO_ANSWER);
        this.handler.set((request, player) -> new Answer(1, "half emoji \uD83D"));
        this.assertFailsAfterDelivery(PacketRequestException.Reason.NO_ANSWER);
    }

    @Test
    void requestsNeedAServerWithTheMod() {
        assertFails(PacketRequestException.Reason.NOT_SENT, this.request.send(new Question(1)));
        this.connection.join();
        assertFails(PacketRequestException.Reason.NOT_SENT, this.request.send(new Question(1)));
    }

    @Test
    void requestsTimeOut() {
        this.join();
        CompletableFuture<Answer> answer = this.request.send(new Question(1));
        this.connection.addSeconds(1.99D);
        this.connection.clientNetwork.tickClient();
        assertFalse(answer.isDone());
        this.connection.addSeconds(0.01D);
        this.connection.clientNetwork.tickClient();
        assertFails(PacketRequestException.Reason.TIMEOUT, answer);
        // The late answer must not break anything
        this.connection.deliver();
        assertFails(PacketRequestException.Reason.TIMEOUT, answer);
    }

    @Test
    void leavingTheServerEndsAllRequests() {
        this.join();
        CompletableFuture<Answer> answer = this.request.send(new Question(1));
        this.connection.clientNetwork.onServerLeft(this.connection.clientListener);
        assertFails(PacketRequestException.Reason.DISCONNECTED, answer);
        assertFails(PacketRequestException.Reason.NOT_SENT, this.request.send(new Question(1)));
    }

    @Test
    void countOfWaitingRequestsIsLimited() {
        this.join();
        List<CompletableFuture<Answer>> answers = new ArrayList<>();
        for (int i = 0; i < PendingRequests.MAX_REQUESTS; i++) answers.add(this.request.send(new Question(i)));
        assertFails(PacketRequestException.Reason.TOO_MANY_REQUESTS, this.request.send(new Question(0)));

        this.connection.deliver();
        // The server also limits how many it answers
        assertEquals(200, answers.stream().filter(CompletableFuture::isDone).count());
        this.connection.addSeconds(2.0D);
        this.connection.clientNetwork.tickClient();
        assertTrue(answers.stream().allMatch(CompletableFuture::isDone));
        assertFalse(this.request.send(new Question(0)).isDone());
    }

    @Test
    void wrongAnswersDontCompleteRequests() {
        this.join();
        CompletableFuture<Answer> answer = this.request.send(new Question(1));
        CompletableFuture<Answer> other = this.otherRequest.send(new Question(1));
        for (String message : List.of("double:99:{}", "double:-1:{}", "double:{}", "double:x:{}", "double:99999999999999:{}", "double::{}", "double:2:{\"number\":5}")) {
            this.connection.sendRawToClient(message);
        }
        this.connection.deliver();
        assertEquals(new Answer(2), answer.join());
        assertFalse(other.isDone());
    }

    @Test
    void brokenAnswersFailTheRequest() {
        this.handler.set((request, player) -> null);
        this.join();
        CompletableFuture<Answer> answer = this.request.send(new Question(1));
        this.connection.sendRawToClient("double:1:{\"number\":\"x\"}");
        this.connection.deliver();
        assertFails(PacketRequestException.Reason.NO_ANSWER, answer);
    }

    @Test
    void errorsWhileReadingAnswersFailTheRequest() {
        PacketCodec<Answer> failingCodec = new PacketCodec<>() {

            @Override
            public String encode(Answer packet) {
                return "x";
            }

            @Override
            public Answer decode(String data) {
                throw new StackOverflowError();
            }

        };
        RequestHandler<Question, Answer> anyAnswer = (request, player) -> new Answer(1);
        this.connection.server.request("failing", Question.class, Answer.class).codecs(PacketCodec.json(Question.class), failingCodec).register(anyAnswer);
        RequestType<Question, Answer> type = this.connection.client.request("failing", Question.class, Answer.class).codecs(PacketCodec.json(Question.class), failingCodec).register(anyAnswer);
        this.join();
        CompletableFuture<Answer> answer = type.send(new Question(1));
        this.connection.deliver();
        assertFails(PacketRequestException.Reason.NO_ANSWER, answer);
    }

    private void join() {
        this.connection.join();
        this.connection.deliver();
        assertTrue(this.connection.client.isServerReady());
    }

    private RequestType<Question, Answer> register(PacketChannel channel) {
        return channel.request("double", Question.class, Answer.class).timeout(Duration.ofSeconds(2L)).register((request, player) -> this.handler.get().answer(request, player));
    }

    private void assertFailsAfterDelivery(PacketRequestException.Reason reason) {
        CompletableFuture<Answer> answer = this.request.send(new Question(1));
        assertFalse(answer.isDone());
        this.connection.deliver();
        assertFails(reason, answer);
    }

    private static void assertFails(PacketRequestException.Reason reason, CompletableFuture<Answer> answer) {
        assertTrue(answer.isDone());
        PacketRequestException exception = assertInstanceOf(PacketRequestException.class, assertThrows(CompletionException.class, answer::join).getCause());
        assertEquals(reason, exception.getReason());
    }

    private record Question(int number) {
    }

    private record Answer(int number, String text) {

        private Answer(int number) {
            this(number, null);
        }

    }

}
