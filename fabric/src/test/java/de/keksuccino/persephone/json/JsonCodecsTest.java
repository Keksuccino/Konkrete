package de.keksuccino.persephone.json;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import de.keksuccino.persephone.properties.PropertyCodec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class JsonCodecsTest {

    private static final Codec<List<Integer>> NUMBERS = Codec.INT.listOf();
    private static final Codec<String> UNWRITABLE = Codec.STRING.flatXmap(DataResult::success, text -> DataResult.error(() -> "Test failure"));

    @Test
    void valuesSurviveWritingAndReading() {
        assertEquals("[1,2]", JsonCodecs.write(NUMBERS, List.of(1, 2)));
        assertEquals(List.of(1, 2), JsonCodecs.read(NUMBERS, " [1,\n2]", "numbers"));
        PropertyCodec<List<Integer>> property = JsonCodecs.createPropertyCodec(NUMBERS, "numbers");
        assertEquals(List.of(3), property.decode(property.encode(List.of(3))));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "[1", "[1] 2", "{}", "[\"a\"]", "[1,\"a\"]", "null"})
    void brokenTextsAreAnErrorButNotForProperties(String json) {
        assertThrows(IllegalArgumentException.class, () -> JsonCodecs.read(NUMBERS, json, "numbers"));
        assertNull(JsonCodecs.createPropertyCodec(NUMBERS, "numbers").decode(json));
    }

    @Test
    void valuesThatCantGetWrittenAreAnError() {
        assertThrows(IllegalStateException.class, () -> JsonCodecs.write(UNWRITABLE, "a"));
    }

}
