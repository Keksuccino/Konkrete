package de.keksuccino.persephone.networking;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.math.BigDecimal;
import java.util.HashSet;
import java.util.Set;

/**
 * The first packet both sides send, to tell the other side that they have the mod.
 */
final class Handshake {

    /** The name of the packet. Part of the network format, so it can never change. */
    static final String NAME = "handshake";
    static final int MAX_FEATURES = 64;
    static final int MAX_FEATURE_LENGTH = 64;

    // These names are part of the network format, so they can never change
    private static final String PROTOCOL_VERSION_KEY = "protocolVersion";
    private static final String FEATURES_KEY = "features";

    private Handshake() {
    }

    /**
     * Values that a channel doesn't use are left out.
     */
    @NotNull
    static String encode(int protocolVersion, @NotNull Set<String> features) {
        JsonObject json = new JsonObject();
        if (protocolVersion > 0) json.addProperty(PROTOCOL_VERSION_KEY, protocolVersion);
        if (!features.isEmpty()) {
            JsonArray array = new JsonArray();
            features.forEach(array::add);
            json.add(FEATURES_KEY, array);
        }
        return JsonPacketCodec.DEFAULT_GSON.toJson(json);
    }

    /**
     * Single values that make no sense get treated like missing ones, so newer versions of Persephone can change them without breaking the whole handshake.
     *
     * @throws JsonParseException If this isn't a JSON object.
     */
    @NotNull
    static PacketPeer parse(@NotNull String data) {
        JsonObject json = JsonPacketCodec.DEFAULT_GSON.fromJson(data, JsonObject.class);
        if (json == null) throw new JsonParseException("The handshake is empty");
        return new PacketPeer(parseVersion(json.get(PROTOCOL_VERSION_KEY)), parseFeatures(json.get(FEATURES_KEY)));
    }

    private static int parseVersion(@Nullable JsonElement element) {
        if ((element == null) || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) return 0;
        try {
            BigDecimal version = element.getAsBigDecimal();
            // The range has to get checked first, because converting numbers like 1E+9999 to an integer is slow
            if ((version.signum() < 0) || (version.compareTo(BigDecimal.valueOf(Integer.MAX_VALUE)) > 0)) return 0;
            return version.intValueExact();
        } catch (ArithmeticException | NumberFormatException ex) {
            return 0;
        }
    }

    @NotNull
    private static Set<String> parseFeatures(@Nullable JsonElement element) {
        if ((element == null) || !element.isJsonArray()) return Set.of();
        Set<String> features = new HashSet<>();
        for (JsonElement feature : element.getAsJsonArray()) {
            if (features.size() >= MAX_FEATURES) break;
            if (!feature.isJsonPrimitive() || !feature.getAsJsonPrimitive().isString()) continue;
            String name = feature.getAsString();
            if (!name.isEmpty() && (name.length() <= MAX_FEATURE_LENGTH)) features.add(name);
        }
        return features;
    }

}
