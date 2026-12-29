package de.keksuccino.persephone.networking;

import com.google.gson.Gson;
import org.jetbrains.annotations.NotNull;
import java.util.Objects;

/**
 * Turns packets into text and back. By default, packets are normal classes or records that get converted to JSON with {@link #json(Class)}. Only write your own codec for packets that need a
 * completely different format. If Gson only needs some type adapters, {@link PacketBuilder#gson(Gson)} is easier.
 *
 * <ul>
 *     <li>Both sides need the same codec, otherwise they can't read the packets of each other.</li>
 *     <li>Codecs have to work in multiple threads at the same time, because {@link #encode(Object)} runs in the thread that sends the packet.</li>
 *     <li>{@link #decode(String)} always runs in the main thread of the side that got the packet, so the game or the server freezes for as long as it takes.</li>
 * </ul>
 */
public interface PacketCodec<T> {

    /**
     * Turns the packet into text. Runs in the thread that sends the packet, so it can run in multiple threads at the same time.
     *
     * @throws Exception If the packet has values that can't get sent. The error only gets logged, and sending the packet returns {@link PacketSendResult#FAILED}.
     */
    @NotNull
    String encode(@NotNull T packet) throws Exception;

    /**
     * Turns the text back into a packet. Runs in the main thread of the side that got it, so it should be fast.
     *
     * @param data Comes from the other side, so it can be anything.
     * @throws Exception If the data isn't valid. The packet then gets ignored, and the error gets logged.
     */
    @NotNull
    T decode(@NotNull String data) throws Exception;

    /**
     * Converts packets to JSON with the normal rules of Gson. Fields that are NULL don't get sent. This is the default for all packets.
     */
    @NotNull
    static <T> PacketCodec<T> json(@NotNull Class<T> packetClass) {
        return json(packetClass, JsonPacketCodec.DEFAULT_GSON);
    }

    /**
     * Converts packets to JSON with special rules, for example with type adapters for types of Minecraft. Both sides need the same rules.
     */
    @NotNull
    static <T> PacketCodec<T> json(@NotNull Class<T> packetClass, @NotNull Gson gson) {
        return new JsonPacketCodec<>(Objects.requireNonNull(packetClass), Objects.requireNonNull(gson));
    }

}
