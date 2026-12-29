package de.keksuccino.persephone.placeholder.placeholders.nbt;

import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderRegistry;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class NbtQueryTest {

    @Test
    void placeholdersKeepTheirValues() {
        assertEquals("{source_type=entity, entity_selector=@s, block_pos=, nbt_path=foodLevel, scale=1.0, return_type=value}", new ClientNbtPlaceholder().getDefaultPlaceholderString().params.toString());
        assertEquals("{source_type=entity, entity_selector=@s, block_pos=, storage_id=, nbt_path=foodLevel, scale=1.0, return_type=value}", new ServerNbtPlaceholder().getDefaultPlaceholderString().params.toString());
        assertEquals(List.of("source_type", "entity_selector", "block_pos", "storage_id", "nbt_path", "scale", "return_type"), PlaceholderRegistry.getParameters(new ServerNbtPlaceholder()).getNames());
    }

    @Test
    void theFormatWorksTheSameInBothPlaceholders() {
        for (String name : List.of("scale", "return_type")) {
            assertSame(PlaceholderRegistry.getParameters(new ClientNbtPlaceholder()).get(name), PlaceholderRegistry.getParameters(new ServerNbtPlaceholder()).get(name), name);
        }
    }

    @Test
    void valuesGetTrimmedAndEmptyOnesAreMissing() {
        DeserializedPlaceholderString placeholder = DeserializedPlaceholderString.of("nbt_data_get_server", "source_type", " entity ", "entity_selector", "@s", "block_pos", "", "storage_id", "  ", "nbt_path", " foodLevel", "scale", " 2.5 ");

        assertEquals(new NbtQuery("entity", "@s", null, null, "foodLevel", null, 2.5D), NbtQuery.of(placeholder));
    }

    @Test
    void invalidScalesAreMissing() {
        for (String scale : List.of("", "abc", "NaN", "Infinity")) {
            assertEquals(new NbtQuery(null, null, null, null, null, null, null), NbtQuery.of(DeserializedPlaceholderString.of("nbt_data_get_server", "scale", scale)));
        }
    }

}
