package de.keksuccino.persephone.level.entity;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Collects what happened to entities in one tick, so all of it fits into a single packet.
 *
 * @param <T> Must never have an entity, a level or the server in it, because they would stay in memory if the server stops before the end of the tick.
 */
final class EntityBatch<T> {

    /** A lot more than what normally happens in a tick. Without a limit, a command that creates a huge amount of entities would also slow down the connections of all players. */
    static final int MAX_SIZE = 1000;

    private static final double POSITION_PRECISION = 1000.0D;

    private Map<String, List<T>> entries = new LinkedHashMap<>();
    private int size = 0;

    boolean isEmpty() {
        return this.size == 0;
    }

    /**
     * If this doesn't take anything anymore until the next {@link #takeAll()}.
     */
    boolean isFull() {
        return this.size >= MAX_SIZE;
    }

    void add(@NotNull ResourceKey<Level> dimension, @NotNull T entry) {
        if (this.isFull()) return;
        this.entries.computeIfAbsent(dimension.identifier().toString(), key -> new ArrayList<>()).add(entry);
        this.size++;
    }

    /**
     * Returns everything by the ID of its dimension, and starts from the beginning.
     */
    @NotNull
    Map<String, List<T>> takeAll() {
        Map<String, List<T>> result = this.entries;
        this.entries = new LinkedHashMap<>();
        this.size = 0;
        return result;
    }

    /**
     * Three decimals are enough for everything, and a lot shorter as text. The result is always a real number, because JSON can't have any others.
     */
    static double round(double coordinate) {
        return Math.round(coordinate * POSITION_PRECISION) / POSITION_PRECISION;
    }

}
