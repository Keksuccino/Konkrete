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
     * Other versions of Persephone read exactly this text, so it can never change.
     */
    @Test
    void textIsFixed() {
        assertEquals("{}", Handshake.encode(0, Set.of()));
        assertEquals("{\"protocolVersion\":3,\"features\":[\"b\",\"a\"]}", Handshake.encode(3, new LinkedHashSet<>(List.of("b", "a"))));
    }

    @Test
    void everythingArrives() {
        PacketPeer peer = Handshake.parse(Handshake.encode(3, Set.of("a", "b")));
        assertEquals(new PacketPeer(3, Set.of("a", "b")), peer);
        assertTrue(peer.hasFeature("a"));
        assertFalse(peer.hasFeature("c"));
    }

    @Test
    void newerVersionsCanAddValues() {
        assertEquals(new PacketPeer(2, Set.of()), Handshake.parse("{\"protocolVersion\":2.0,\"somethingNew\":{}}"));
    }

    @Test
    void missingAndInvalidValuesGetIgnored() {
        for (String value : List.of("null", "\"1\"", "true", "1.5", "-1", "2147483648", "1E+9999", "[1]", "{}")) {
            assertEquals(new PacketPeer(0, Set.of()), Handshake.parse("{\"protocolVersion\":" + value + ",\"features\":" + value + "}"), value);
        }
        assertEquals(new PacketPeer(0, Set.of()), Handshake.parse("{}"));
        assertEquals(Set.of("a"), Handshake.parse("{\"features\":[1,null,[],\"\",\"a\",\"" + "x".repeat(65) + "\"]}").features());
    }

    @Test
    void countOfFeaturesIsLimited() {
        String features = IntStream.range(0, 1000).mapToObj(i -> "\"f" + i + "\"").collect(Collectors.joining(","));
        assertEquals(Handshake.MAX_FEATURES, Handshake.parse("{\"features\":[" + features + "]}").features().size());
    }

    @Test
    void otherJsonIsNoHandshake() {
        for (String data : List.of("", "null", "[]", "1", "{", "{\"a\":" + "[".repeat(100_000))) {
            assertThrows(JsonParseException.class, () -> Handshake.parse(data));
        }
    }

}
