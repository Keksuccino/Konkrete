package de.keksuccino.persephone.networking;

import com.google.gson.Gson;
import org.jetbrains.annotations.NotNull;
import java.util.Objects;
import java.util.function.BiConsumer;

/**
 * Registers a packet, see {@link PacketChannel#clientbound(String, Class)} and {@link PacketChannel#serverbound(String, Class)}.
 */
public final class PacketBuilder<T, H> {

    private final String name;
    private final Class<T> packetClass;
    private final BiConsumer<PacketBuilder<T, H>, H> registration;
    private PacketCodec<T> codec;
    private int maxPerSecond;

    PacketBuilder(@NotNull String name, @NotNull Class<T> packetClass, @NotNull BiConsumer<PacketBuilder<T, H>, H> registration) {
        this.name = Objects.requireNonNull(name);
        this.packetClass = Objects.requireNonNull(packetClass);
        this.registration = registration;
        this.codec = PacketCodec.json(packetClass);
    }

    /**
     * Uses special JSON rules for this packet, for example because it needs own type adapters.
     */
    @NotNull
    public PacketBuilder<T, H> gson(@NotNull Gson gson) {
        return this.codec(PacketCodec.json(this.packetClass, gson));
    }

    @NotNull
    public PacketBuilder<T, H> codec(@NotNull PacketCodec<T> codec) {
        this.codec = Objects.requireNonNull(codec);
        return this;
    }

    /**
     * Ignores packets if the other side sends more of them than this. Good for serverbound packets that make the server do a lot of work, because modified clients can send as many as they want.
     * There is no limit by default, except for the general one of the {@link PacketChannel}.
     */
    @NotNull
    public PacketBuilder<T, H> maxPerSecond(int maxPerSecond) {
        if (maxPerSecond <= 0) throw new IllegalArgumentException("The limit has to be positive: " + maxPerSecond);
        this.maxPerSecond = maxPerSecond;
        return this;
    }

    /**
     * @throws IllegalStateException If the game already finished loading.
     */
    public void register(@NotNull H handler) {
        this.registration.accept(this, Objects.requireNonNull(handler));
    }

    @NotNull
    String name() {
        return this.name;
    }

    @NotNull
    Class<T> packetClass() {
        return this.packetClass;
    }

    @NotNull
    PacketCodec<T> codec() {
        return this.codec;
    }

    /** 0 if there is no limit. */
    int maxPerSecond() {
        return this.maxPerSecond;
    }

}
