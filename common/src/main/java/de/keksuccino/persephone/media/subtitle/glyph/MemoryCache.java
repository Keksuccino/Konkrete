package de.keksuccino.persephone.media.subtitle.glyph;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Iterator;
import java.util.LinkedHashMap;

/**
 * Keeps things that are expensive to make, until they need too much memory. Then the ones that weren't used for the longest time have to go. Things that the last frame needed are allowed to need a few times more, because the next one
 * most likely needs them again.
 */
public final class MemoryCache<K, V> {

    /** What an entry needs apart from its value, roughly. */
    private static final int ENTRY_SIZE = 200;
    /** How many times larger than normal the cache can get for the things of a single frame. */
    private static final int FRAME_FACTOR = 4;

    private final long maxSize;
    /** The entry that wasn't used for the longest time comes first. */
    private final LinkedHashMap<K, Entry<V>> entries = new LinkedHashMap<>(256, 0.75F, true);
    private long size;
    private long frame;

    /**
     * @param maxSize In bytes.
     */
    public MemoryCache(long maxSize) {
        this.maxSize = maxSize;
    }

    /**
     * Starts a new frame and removes what doesn't fit anymore.
     */
    public void nextFrame() {
        this.frame++;
        if (this.size <= this.maxSize) return;
        Iterator<Entry<V>> iterator = this.entries.values().iterator();
        while ((this.size > this.maxSize) && iterator.hasNext()) {
            Entry<V> entry = iterator.next();
            if (entry.lastUse >= (this.frame - 1)) return;
            this.size -= entry.size;
            iterator.remove();
        }
    }

    /**
     * @param key Can get changed and used for something else afterwards.
     */
    @Nullable
    public V get(@NotNull K key) {
        Entry<V> entry = this.entries.get(key);
        if (entry == null) return null;
        entry.lastUse = this.frame;
        return entry.value;
    }

    /**
     * @param key Must never change anymore, and not be there already.
     * @param size How many bytes the value needs.
     */
    public void put(@NotNull K key, @NotNull V value, long size) {
        Entry<V> entry = new Entry<>(value, size + ENTRY_SIZE);
        entry.lastUse = this.frame;
        this.entries.put(key, entry);
        this.size += entry.size;
        if (this.size > (this.maxSize * FRAME_FACTOR)) this.shrink();
    }

    /**
     * Removes the oldest entries, even if this frame has used them. Whoever uses them right now has them already.
     */
    private void shrink() {
        Iterator<Entry<V>> iterator = this.entries.values().iterator();
        while ((this.size > (this.maxSize * FRAME_FACTOR)) && iterator.hasNext()) {
            this.size -= iterator.next().size;
            iterator.remove();
        }
    }

    public void clear() {
        this.entries.clear();
        this.size = 0;
    }

    long getSize() {
        return this.size;
    }

    private static final class Entry<V> {

        private final V value;
        private final long size;
        private long lastUse;

        private Entry(@NotNull V value, long size) {
            this.value = value;
            this.size = size;
        }

    }

}
