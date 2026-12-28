package de.keksuccino.persephone.networking;

import org.jetbrains.annotations.NotNull;
import java.util.Set;

/**
 * What the other side of a connection told about its version of a {@link PacketChannel}.
 *
 * @param protocolVersion See {@link PacketChannel.Builder#protocolVersion(int)}. 0 if the other side didn't tell a version.
 * @param features See {@link PacketChannel.Builder#feature(String)}.
 */
public record PacketPeer(int protocolVersion, @NotNull Set<String> features) {

    public PacketPeer {
        features = Set.copyOf(features);
    }

    public boolean hasFeature(@NotNull String feature) {
        return this.features.contains(feature);
    }

}
