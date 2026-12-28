package de.keksuccino.persephone.placeholder.placeholders.remote;

import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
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

    private final List<ServerValueSource<Q>> sources = new CopyOnWriteArrayList<>();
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
        this.sources.add(Objects.requireNonNull(source));
        this.clockMillis = clockMillis;
        this.connection = connection;
    }

    /**
     * Adds a source that gets used on servers where no source before it is available, for example for servers that have an old version of a mod, but not Persephone. Best to call while the game starts.
     */
    public void addFallbackSource(@NotNull ServerValueSource<Q> source) {
        this.sources.add(Objects.requireNonNull(source));
    }

    /**
     * @param dps Everything that is the same in the text shares its value. So if a value of the placeholder comes from another placeholder and changes, this returns the old result until the new one is
     *            there, instead of an empty text.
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
        ServerValueSource<Q> source = this.findSource();
        if (source == null) return;
        value.requestedAt = now;
        value.waiting = true;
        source.request(query.get()).whenComplete((answer, failure) -> {
            // Failures keep waiting until it is time to ask again, otherwise the client would ask in every frame
            if (failure != null) return;
            value.text = (answer != null) ? answer : NO_VALUE;
            value.answeredAt = this.clockMillis.getAsLong();
            value.answered = true;
            value.waiting = false;
        });
    }

    @Nullable
    private ServerValueSource<Q> findSource() {
        for (ServerValueSource<Q> source : this.sources) {
            if (source.isAvailable()) return source;
        }
        return null;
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
