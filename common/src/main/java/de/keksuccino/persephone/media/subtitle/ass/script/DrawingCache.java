package de.keksuccino.persephone.media.subtitle.ass.script;

import org.jetbrains.annotations.NotNull;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Keeps the shapes of the drawings that got used last. Signs that follow the camera are thousands of events with the same few drawings.
 */
final class DrawingCache {

    /** In bytes, for the text and the shapes together. */
    private static final int MAX_SIZE = 8 << 20;
    /** What an entry needs without its arrays, roughly. */
    private static final int ENTRY_SIZE = 200;

    private final Map<Key, AssShape> shapes = new LinkedHashMap<>(16, 0.75F, true);
    private long size;

    /**
     * Gives the shape of a drawing.
     */
    @NotNull
    AssShape get(byte @NotNull [] data, int start, int end) {
        byte[] text = Arrays.copyOfRange(data, start, end);
        Key key = new Key(text, Arrays.hashCode(text));
        AssShape shape = this.shapes.get(key);
        if (shape != null) return shape;
        shape = DrawingParser.parse(text, 0, text.length);
        this.shapes.put(key, shape);
        this.size += getSize(key, shape);
        // The new one is the last one, and always stays
        for (Iterator<Map.Entry<Key, AssShape>> entries = this.shapes.entrySet().iterator(); (this.size > MAX_SIZE) && (this.shapes.size() > 1); ) {
            Map.Entry<Key, AssShape> oldest = entries.next();
            this.size -= getSize(oldest.getKey(), oldest.getValue());
            entries.remove();
        }
        return shape;
    }

    private static long getSize(Key key, AssShape shape) {
        return (long) ENTRY_SIZE + key.text.length + shape.outline().getMemorySize();
    }

    private record Key(byte @NotNull [] text, int hash) {

        @Override
        public boolean equals(Object other) {
            return (other instanceof Key key) && (this.hash == key.hash) && Arrays.equals(this.text, key.text);
        }

        @Override
        public int hashCode() {
            return this.hash;
        }

    }

}
