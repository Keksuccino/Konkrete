package de.keksuccino.persephone.networking;

import com.google.gson.Gson;
import org.jetbrains.annotations.NotNull;
import java.util.Objects;

/**
 * Turns packets into text and back. By default, packets are normal classes or records that get converted to JSON with {@link #json(Class)}.
 */
public interface PacketCodec<T> {

    /**
     * @throws Exception If the packet has values that can't get sent.
     */
    @NotNull
    String encode(@NotNull T packet) throws Exception;

    /**
     * @param data Comes from the other side, so it can be anything.
     * @throws Exception If the data isn't valid. The packet then gets ignored.
     */
    @NotNull
    T decode(@NotNull String data) throws Exception;

    /**
     * Fields that are NULL don't get sent.
     */
    @NotNull
    static <T> PacketCodec<T> json(@NotNull Class<T> packetClass) {
        return json(packetClass, JsonPacketCodec.DEFAULT_GSON);
    }

    @NotNull
    static <T> PacketCodec<T> json(@NotNull Class<T> packetClass, @NotNull Gson gson) {
        return new JsonPacketCodec<>(Objects.requireNonNull(packetClass), Objects.requireNonNull(gson));
    }

}
