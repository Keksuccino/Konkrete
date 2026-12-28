package de.keksuccino.persephone.networking;

import com.google.gson.JsonParseException;
import org.junit.jupiter.api.Test;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import static org.junit.jupiter.api.Assertions.*;

class HandshakeTest {

    /**
     * Other versions of mods read exactly this text, so it can never change.
     */
    @Test
    void textIsFixed() {
        assertEquals("{\"bridgeProtocolVersion\":1}", Handshake.encode(0, Set.of()));
        assertEquals("{\"bridgeProtocolVersion\":1,\"protocolVersion\":3,\"features\":[\"b\",\"a\"]}", Handshake.encode(3, new LinkedHashSet<>(List.of("b", "a"))));
    }

    @Test
    void everythingArrives() {
        Handshake handshake = Handshake.parse(Handshake.encode(3, Set.of("a", "b")));
        assertTrue(handshake.supportsChunks());
        assertEquals(new PacketPeer(3, Set.of("a", "b")), handshake.peer());
        assertTrue(handshake.peer().hasFeature("a"));
        assertFalse(handshake.peer().hasFeature("c"));
    }

    @Test
    void newerVersionsStillSupportChunks() {
        assertTrue(Handshake.parse("{\"bridgeProtocolVersion\":2,\"somethingNew\":{}}").supportsChunks());
        assertTrue(Handshake.parse("{\"bridgeProtocolVersion\":1.0}").supportsChunks());
    }

    @Test
    void missingAndInvalidValuesGetIgnored() {
        for (String value : List.of("null", "\"1\"", "true", "1.5", "-1", "2147483648", "1E+9999", "[1]", "{}")) {
            Handshake handshake = Handshake.parse("{\"bridgeProtocolVersion\":" + value + ",\"protocolVersion\":" + value + ",\"features\":" + value + "}");
            assertEquals(0, handshake.chunkVersion(), value);
            assertEquals(new PacketPeer(0, Set.of()), handshake.peer(), value);
        }
        assertEquals(0, Handshake.parse("{}").chunkVersion());
        assertEquals(Set.of("a"), Handshake.parse("{\"features\":[1,null,[],\"\",\"a\",\"" + "x".repeat(65) + "\"]}").peer().features());
    }

    @Test
    void countOfFeaturesIsLimited() {
        String features = IntStream.range(0, 1000).mapToObj(i -> "\"f" + i + "\"").collect(Collectors.joining(","));
        assertEquals(Handshake.MAX_FEATURES, Handshake.parse("{\"features\":[" + features + "]}").peer().features().size());
    }

    @Test
    void otherJsonIsNoHandshake() {
        for (String data : List.of("", "null", "[]", "1", "{", "{\"a\":" + "[".repeat(100_000))) {
            assertThrows(JsonParseException.class, () -> Handshake.parse(data));
        }
    }

}
