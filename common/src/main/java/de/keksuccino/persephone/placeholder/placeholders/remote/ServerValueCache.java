package de.keksuccino.persephone.placeholder.placeholders.remote;

import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;
import org.jetbrains.annotations.NotNull;

import java.lang.ref.WeakReference;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * The values of placeholders that only the server knows. Placeholders get replaced every frame and can't wait, so they always get the last known value, while this asks the server for a new one.
 *
 * <p>Values only get requested while a placeholder asks for them, so everything stops on its own as soon as no text shows the placeholder anymore. They never get kept for another server.</p>
 *
 * <p>Only works in the main thread of the client.</p>
 */
public final class ServerValueCache<Q> {

    /** Servers tick 20 times per second, so asking more often only costs traffic. */
    static final long REFRESH_MILLIS = 100L;
    /** After this time without an answer, the server gets asked again. */
    static final long RETRY_MILLIS = 2000L;
    static final int MAX_VALUES = 1024;

    private static final String NO_VALUE = "";

    private final ServerValueSource<Q> source;
    private final LongSupplier clockMillis;
    private final Supplier<Object> connection;
    /** The values that nobody asked for the longest time come first. */
    private final Map<String, CachedValue> values = new LinkedHashMap<>(16, 0.75F, true) {

        @Override
        protected boolean removeEldestEntry(@NotNull Map.Entry<String, CachedValue> eldest) {
            return this.size() > MAX_VALUES;
        }

    };
    private WeakReference<Object> valuesConnection = new WeakReference<>(null);

    public ServerValueCache(@NotNull ServerValueSource<Q> source) {
        this(source, Util::getMillis, () -> Minecraft.getInstance().getConnection());
    }

    ServerValueCache(@NotNull ServerValueSource<Q> source, @NotNull LongSupplier clockMillis, @NotNull Supplier<Object> connection) {
        this.source = Objects.requireNonNull(source);
        this.clockMillis = clockMillis;
        this.connection = connection;
    }

    /**
     * Returns the last known value of the placeholder, and asks the server for a new one if the old one is outdated. Never waits for the server, so it can get called in every frame. Only works in the
     * main thread of the client.
     *
     * @param dps Every value belongs to the raw text of its placeholder, in which the placeholders in the parameters aren't replaced yet. So placeholders with the same raw text share one value. If a
     *            placeholder in the parameters returns something new, this still returns the old value until the server answered. Otherwise, the text would be empty for a moment after every change.
     * @param query Only gets created if the server gets asked.
     * @return The last known value, or an empty text if there is none yet.
     */
    @NotNull
    public String get(@NotNull DeserializedPlaceholderString dps, @NotNull Supplier<Q> query) {
        if (!this.checkConnection()) return NO_VALUE;
        // Placeholders that don't come from a text have no text to share
        String key = dps.placeholderString.isEmpty() ? dps.toString() : dps.placeholderString;
        CachedValue value = this.values.computeIfAbsent(key, ignored -> new CachedValue());
        long now = this.clockMillis.getAsLong();
        if (value.needsRequest(now)) this.request(value, query, now);
        return value.text;
    }

    /**
     * @return FALSE if there is no server.
     */
    private boolean checkConnection() {
        Object current = this.connection.get();
        if (current != this.valuesConnection.get()) {
            this.values.clear();
            this.valuesConnection = new WeakReference<>(current);
        }
        return current != null;
    }

    private void request(@NotNull CachedValue value, @NotNull Supplier<Q> query, long now) {
        if (!this.source.isAvailable()) return;
        value.requestedAt = now;
        value.waiting = true;
        this.source.request(query.get()).whenComplete((answer, failure) -> {
            // Failures keep waiting until it is time to ask again, otherwise the client would ask in every frame
            if (failure != null) return;
            value.text = (answer != null) ? answer : NO_VALUE;
            value.answeredAt = this.clockMillis.getAsLong();
            value.answered = true;
            value.waiting = false;
        });
    }

    private static final class CachedValue {

        @NotNull
        private String text = NO_VALUE;
        private boolean answered;
        private long answeredAt;
        private boolean waiting;
        private long requestedAt;

        private boolean needsRequest(long now) {
            if (this.waiting) return (now - this.requestedAt) > RETRY_MILLIS;
            return !this.answered || ((now - this.answeredAt) > REFRESH_MILLIS);
        }

    }

}
