package de.keksuccino.persephone.networking;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Everything that can get sent in one direction. Both directions have their own registry, so a client can never make the server run something that only got registered for clients, and the other way
 * around. Messages don't tell their direction, so this is what keeps them on the right side, also in singleplayer, where both sides run in the same process.
 */
final class MessageRegistry<S> {

    private final String description;
    private final Map<String, Incoming<S>> incoming = new ConcurrentHashMap<>();
    private final Map<Class<?>, Outgoing<?>> outgoing = new ConcurrentHashMap<>();

    MessageRegistry(@NotNull String description) {
        this.description = description;
    }

    synchronized void register(@NotNull String name, int maxPerSecond, @NotNull MessageHandler<S> handler) {
        this.checkName(name);
        this.incoming.put(name, new Incoming<>(name, maxPerSecond, handler));
    }

    synchronized <T> void registerPacket(@NotNull PacketBuilder<T, ?> packet, @NotNull MessageHandler<S> handler) {
        this.checkName(packet.name());
        if (this.outgoing.containsKey(packet.packetClass())) throw new IllegalArgumentException("There already is a " + this.description + " packet with the class " + packet.packetClass().getName());
        this.outgoing.put(packet.packetClass(), new Outgoing<>(packet.name(), packet.codec()));
        this.incoming.put(packet.name(), new Incoming<>(packet.name(), packet.maxPerSecond(), handler));
    }

    private void checkName(@NotNull String name) {
        if (name.isEmpty() || (name.indexOf(PacketChannel.NAME_SEPARATOR) >= 0)) throw new IllegalArgumentException("Packet names can't be empty or contain colons: '" + name + "'");
        if (this.incoming.containsKey(name)) throw new IllegalArgumentException("There already is a " + this.description + " packet with the name '" + name + "'");
    }

    @Nullable
    Incoming<S> getIncoming(@NotNull String name) {
        return this.incoming.get(name);
    }

    /**
     * @throws IllegalArgumentException If the packet didn't get registered for this direction.
     */
    @SuppressWarnings("unchecked")
    @NotNull
    <T> Outgoing<T> getOutgoing(@NotNull T packet) {
        Outgoing<?> packetType = this.outgoing.get(packet.getClass());
        if (packetType == null) throw new IllegalArgumentException("The class " + packet.getClass().getName() + " didn't get registered as " + this.description + " packet");
        return (Outgoing<T>) packetType;
    }

    /**
     * @param maxPerSecond 0 if there is no limit.
     */
    record Incoming<S>(@NotNull String name, int maxPerSecond, @NotNull MessageHandler<S> handler) {
    }

    record Outgoing<T>(@NotNull String name, @NotNull PacketCodec<T> codec) {
    }

}
