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
     * Uses special JSON rules for this packet, for example because it needs type adapters for types of Minecraft. Both sides need the same rules. Replaces everything that got set with
     * {@link #codec(PacketCodec)} before.
     */
    @NotNull
    public PacketBuilder<T, H> gson(@NotNull Gson gson) {
        return this.codec(PacketCodec.json(this.packetClass, gson));
    }

    /**
     * Uses a text format of your own for this packet instead of JSON. Both sides need the same one. If Gson only needs some type adapters, {@link #gson(Gson)} is easier.
     */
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
     * Finishes the registration. Without this, the packet can't get sent or received.
     *
     * <p>Has to get called on clients and on dedicated servers, because the side that sends the packet has to know it too. The handler still only runs on the side that receives it.</p>
     *
     * @throws IllegalStateException If the game already finished loading.
     * @throws IllegalArgumentException If the name is empty, contains a colon or is {@code handshake}, or if there already is a packet with the same name or class for this direction.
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
