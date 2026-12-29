package de.keksuccino.persephone.networking;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import org.jetbrains.annotations.NotNull;

record JsonPacketCodec<T>(@NotNull Class<T> packetClass, @NotNull Gson gson) implements PacketCodec<T> {

    /** Never change its settings. The other side can have another version of Persephone, which still has to be able to read the text. */
    static final Gson DEFAULT_GSON = new Gson();

    @Override
    @NotNull
    public String encode(@NotNull T packet) {
        return this.gson.toJson(packet, this.packetClass);
    }

    @Override
    @NotNull
    public T decode(@NotNull String data) {
        // Gson refuses JSON that is nested too deeply, so nobody can cause a stack overflow here
        T packet = this.gson.fromJson(data, this.packetClass);
        if (packet == null) throw new JsonParseException("The packet is empty");
        return packet;
    }

}
