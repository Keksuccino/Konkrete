package de.keksuccino.persephone.placeholder.placeholders.remote;

import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ServerValueCacheTest {

    private static final DeserializedPlaceholderString PLACEHOLDER = new DeserializedPlaceholderString("test", null, "{\"placeholder\":\"test\"}");

    private final FakeServer server = new FakeServer();
    private long nowMillis = 5000L;
    private Object connection = new Object();
    private final ServerValueCache<String> cache = new ServerValueCache<>(this.server, () -> this.nowMillis, () -> this.connection);

    @Test
    void valuesAreEmptyUntilTheFirstAnswer() {
        assertEquals("", this.get("query"));
        assertEquals("", this.get("query"));
        assertEquals(List.of("query"), this.server.queries);

        this.server.answer("5");
        assertEquals("5", this.get("query"));
    }

    @Test
    void oldValuesStayWhileTheServerWorksOnNewOnes() {
        this.get("first");
        this.server.answer("5");
        this.nowMillis += ServerValueCache.REFRESH_MILLIS;
        this.get("second");
        assertEquals(1, this.server.queries.size());

        this.nowMillis++;
        assertEquals("5", this.get("second"));
        assertEquals("5", this.get("second"));
        assertEquals(List.of("first", "second"), this.server.queries);
        this.server.answer("6");
        assertEquals("6", this.get("second"));
    }

    @Test
    void nothingGetsRequestedWithoutPlaceholders() {
        this.get("query");
        this.server.answer("5");
        this.nowMillis += 60_000L;

        assertEquals(1, this.server.queries.size());
    }

    @Test
    void theServerGetsAskedAgainIfItDoesNotAnswer() {
        this.get("query");
        this.nowMillis += ServerValueCache.RETRY_MILLIS;
        this.get("query");
        assertEquals(1, this.server.queries.size());

        this.nowMillis++;
        this.get("query");
        assertEquals(2, this.server.queries.size());
    }

    /**
     * Servers also refuse to answer if the player asks for too much, so asking again right away would make it worse.
     */
    @Test
    void failuresKeepTheOldValueAndWaitBeforeTheNextRequest() {
        this.get("query");
        this.server.answer("5");
        this.nowMillis += ServerValueCache.REFRESH_MILLIS + 1L;
        this.get("query");
        this.server.fail();

        this.nowMillis += ServerValueCache.REFRESH_MILLIS + 1L;
        assertEquals("5", this.get("query"));
        assertEquals(2, this.server.queries.size());
        this.nowMillis += ServerValueCache.RETRY_MILLIS;
        this.get("query");
        assertEquals(3, this.server.queries.size());
    }

    @Test
    void valuesNeverMoveToAnotherServer() {
        this.get("query");
        this.server.answer("5");
        this.get("query");
        this.nowMillis += ServerValueCache.REFRESH_MILLIS + 1L;
        this.get("query");

        this.connection = new Object();
        assertEquals("", this.get("query"));
        // The answer of the old server
        this.server.pending.getFirst().complete("secret");
        assertEquals("", this.get("query"));

        this.connection = null;
        assertEquals("", this.get("query"));
        assertEquals(3, this.server.queries.size());
    }

    @Test
    void serversWithoutThePacketsNeverGetAsked() {
        this.server.available = false;
        assertEquals("", this.get("query"));
        assertEquals(List.of(), this.server.queries);

        // Servers tell that they support it a moment after joining, which must not cause a delay
        this.server.available = true;
        this.get("query");
        assertEquals(1, this.server.queries.size());
    }

    @Test
    void fallbackSourcesOnlyGetUsedIfTheFirstOneIsNotAvailable() {
        FakeServer fallback = new FakeServer();
        this.cache.addFallbackSource(fallback);
        this.server.available = false;
        this.get("query");
        fallback.answer("5");
        assertEquals("5", this.get("query"));

        this.server.available = true;
        this.nowMillis += ServerValueCache.REFRESH_MILLIS + 1L;
        this.get("query");
        assertEquals(1, fallback.queries.size());
        assertEquals(1, this.server.queries.size());
    }

    @Test
    void everyPlaceholderHasItsOwnValue() {
        DeserializedPlaceholderString first = DeserializedPlaceholderString.of("test", "name", "first");
        DeserializedPlaceholderString second = DeserializedPlaceholderString.of("test", "name", "second");
        this.cache.get(first, () -> "first");
        this.cache.get(second, () -> "second");
        this.server.answer("1");
        this.server.answer("2");

        assertEquals("1", this.cache.get(first, () -> "first"));
        assertEquals("2", this.cache.get(second, () -> "second"));
    }

    @Test
    void theNumberOfValuesIsLimited() {
        this.cache.get(PLACEHOLDER, () -> "kept");
        this.server.answer("kept");
        for (int i = 0; i < (ServerValueCache.MAX_VALUES * 2); i++) {
            String name = String.valueOf(i);
            this.cache.get(DeserializedPlaceholderString.of("test", "name", name), () -> name);
            if ((i % 100) == 0) assertEquals("kept", this.cache.get(PLACEHOLDER, () -> "kept"));
        }
        int requests = this.server.queries.size();
        this.cache.get(DeserializedPlaceholderString.of("test", "name", "0"), () -> "0");

        assertEquals(requests + 1, this.server.queries.size());
    }

    @NotNull
    private String get(@NotNull String query) {
        return this.cache.get(PLACEHOLDER, () -> query);
    }

    private static final class FakeServer implements ServerValueSource<String> {

        private final List<String> queries = new ArrayList<>();
        private final List<CompletableFuture<String>> pending = new ArrayList<>();
        private boolean available = true;

        @Override
        public boolean isAvailable() {
            return this.available;
        }

        @Override
        @NotNull
        public CompletableFuture<String> request(@NotNull String query) {
            this.queries.add(query);
            CompletableFuture<String> answer = new CompletableFuture<>();
            this.pending.add(answer);
            return answer;
        }

        private void answer(@NotNull String value) {
            this.pending.removeFirst().complete(value);
        }

        private void fail() {
            this.pending.removeFirst().completeExceptionally(new IllegalStateException("Failed"));
        }

    }

}
