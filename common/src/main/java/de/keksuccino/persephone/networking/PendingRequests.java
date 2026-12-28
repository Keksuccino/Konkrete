package de.keksuccino.persephone.networking;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * The requests of one connection that wait for their answer. Never completes them itself, because that runs code of other mods, which must not happen inside of the lock.
 */
final class PendingRequests {

    static final int MAX_REQUESTS = 1024;
    static final int FULL = -1;

    private final Map<Integer, Pending<?>> requests = new HashMap<>();
    private int lastId;

    /**
     * @return The ID of the request, or {@link #FULL}.
     */
    synchronized <A> int add(@NotNull RequestType<?, A> type, @NotNull CompletableFuture<A> future, long deadlineNanos) {
        if (this.requests.size() >= MAX_REQUESTS) return FULL;
        do {
            this.lastId = (this.lastId == Integer.MAX_VALUE) ? 1 : (this.lastId + 1);
        } while (this.requests.containsKey(this.lastId));
        this.requests.put(this.lastId, new Pending<>(type, future, deadlineNanos));
        return this.lastId;
    }

    /**
     * @return NULL if there is no request of this type with this ID, for example because it already timed out.
     */
    @SuppressWarnings("unchecked")
    @Nullable
    synchronized <A> CompletableFuture<A> remove(@NotNull RequestType<?, A> type, int id) {
        Pending<?> pending = this.requests.get(id);
        if ((pending == null) || (pending.type != type)) return null;
        this.requests.remove(id);
        return (CompletableFuture<A>) pending.future;
    }

    @NotNull
    synchronized List<Pending<?>> removeExpired(long nowNanos) {
        if (this.requests.isEmpty()) return List.of();
        List<Pending<?>> expired = new ArrayList<>();
        Iterator<Pending<?>> iterator = this.requests.values().iterator();
        while (iterator.hasNext()) {
            Pending<?> pending = iterator.next();
            if ((nowNanos - pending.deadlineNanos) < 0L) continue;
            iterator.remove();
            expired.add(pending);
        }
        return expired;
    }

    @NotNull
    synchronized List<Pending<?>> removeAll() {
        List<Pending<?>> all = List.copyOf(this.requests.values());
        this.requests.clear();
        return all;
    }

    record Pending<A>(@NotNull RequestType<?, A> type, @NotNull CompletableFuture<A> future, long deadlineNanos) {

        void fail(@NotNull PacketRequestException.Reason reason) {
            this.future.completeExceptionally(new PacketRequestException(this.type.getName(), reason));
        }

    }

}
