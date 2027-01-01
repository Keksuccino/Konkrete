package de.keksuccino.persephone.event;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import de.keksuccino.persephone.condition.ConditionInstance;
import de.keksuccino.persephone.media.image.LogCapture;
import de.keksuccino.persephone.util.ReportingMapCodec;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class EventTriggerCodecTest {

    @Test
    void triggersSurviveSavingAndLoading() {
        EventTrigger trigger = EventTrigger.of("persephone_test_codec_unknown").withName("Some \"name\"").withModId("some_mod").withConditions(ConditionInstance.of("persephone_test_some_condition", "key", "$$text"));
        for (EventTrigger saved : new EventTrigger[] {trigger, EventTrigger.of("persephone_test_codec_unknown")}) {
            EventTrigger fromJson = EventTrigger.fromJson(saved.toJson());
            assertEquals(saved, fromJson);
            assertEquals(saved.getModId(), fromJson.getModId());
            Tag nbt = EventTrigger.CODEC.encodeStart(NbtOps.INSTANCE, saved).getOrThrow();
            assertEquals(saved, EventTrigger.CODEC.parse(NbtOps.INSTANCE, nbt).getOrThrow());
            assertEquals(saved, EventTrigger.PROPERTY_CODEC.decode(EventTrigger.PROPERTY_CODEC.encode(saved)));
        }
    }

    /** Files of users have this format, so this test must never change, except for new things in the format. */
    @Test
    void formatStaysTheSame() {
        String json = """
                {"event":"persephone_test_codec_unknown","name":"Name","mod":"some_mod","id":"some-id",
                 "conditions":{"conditions":[{"condition":"persephone_test_some_condition","params":{"key":"value"},"id":"other-id"}]}}""";
        EventTrigger trigger = EventTrigger.fromJson(json);
        assertEquals("persephone_test_codec_unknown", trigger.getEventIdentifier());
        assertEquals("Name", trigger.getName());
        assertEquals("some_mod", trigger.getModId());
        assertEquals("some-id", trigger.getIdentifier());
        assertEquals("other-id", trigger.getConditions().getAllInstances().getFirst().getIdentifier());
        assertEquals(JsonParser.parseString(json), JsonParser.parseString(trigger.toJson()));
    }

    @Test
    void shortVersionsGetTheirOwnIdentifier() {
        for (EventTrigger trigger : new EventTrigger[] {EventTrigger.fromJson("\"persephone_test_codec_unknown\""), EventTrigger.fromJson("{\"event\":\"persephone_test_codec_unknown\"}"), EventTrigger.CODEC.parse(NbtOps.INSTANCE, StringTag.valueOf("persephone_test_codec_unknown")).getOrThrow()}) {
            assertEquals("persephone_test_codec_unknown", trigger.getEventIdentifier());
            assertTrue(trigger.getConditions().isEmpty());
            assertNull(trigger.getName());
            assertNotEquals(trigger.getIdentifier(), EventTrigger.fromJson("\"persephone_test_codec_unknown\"").getIdentifier());
            assertEquals(trigger, EventTrigger.fromJson(trigger.toJson()));
        }
    }

    @Test
    void registeredEventsGetSavedWithTheirCurrentIdentifierAndMod() {
        TestEvents.register(TestEvents.builder("codec_renamed").legacyIdentifiers("Old Codec Name"));
        JsonObject json = JsonParser.parseString(EventTrigger.fromJson("{\"event\":\"Old Codec Name\",\"mod\":\"wrong_mod\"}").toJson()).getAsJsonObject();
        assertEquals("persephone_test_codec_renamed", json.get("event").getAsString());
        assertEquals(TestEvents.MOD_ID, json.get("mod").getAsString());
    }

    @Test
    void unknownFieldsOnlyGetReported() {
        try (LogCapture problems = LogCapture.problemsOf(ReportingMapCodec.class)) {
            assertEquals("Name", EventTrigger.fromJson("{\"event\":\"a\",\"name\":\"Name\",\"condition\":[]}").getName());
            assertEquals(1, problems.messages().size());
            EventTrigger.fromJson("{\"event\":\"a\",\"name\":\"Name\",\"mod\":\"mod\",\"id\":\"id\",\"conditions\":[]}");
            EventTrigger.fromJson("\"a\"");
            assertEquals(1, problems.messages().size());
        }
    }

    /** Broken conditions must not get lost quietly, or the trigger would run much more often than it should. */
    @ParameterizedTest
    @ValueSource(strings = {"", "{", "not json", "5", "null", "[]", "{}", "{\"event\":5}", "{\"name\":\"Name\"}", "{\"event\":\"a\",\"name\":5}", "{\"event\":\"a\",\"conditions\":5}", "{\"event\":\"a\",\"conditions\":{\"mode\":\"wrong\",\"conditions\":[]}}", "{\"event\":\"a\",\"conditions\":[{\"params\":{}}]}"})
    void brokenJsonIsAnError(String json) {
        assertThrows(IllegalArgumentException.class, () -> EventTrigger.fromJson(json));
        assertNull(EventTrigger.PROPERTY_CODEC.decode(json));
    }

    /** Most of Minecraft's own code also uses what a codec could read of something broken, for example everything that reads NBT. */
    @Test
    void brokenTriggersNeverLoadWithoutTheirConditions() {
        JsonElement json = JsonParser.parseString("[{\"event\":\"a\"},{\"event\":\"b\",\"conditions\":5},{\"event\":\"c\",\"conditions\":[{\"condition\":\"d\"},{}]},{\"event\":\"e\",\"name\":5}]");
        List<EventTrigger> triggers = EventTrigger.CODEC.listOf().parse(JsonOps.INSTANCE, json).resultOrPartial().orElseThrow();
        assertEquals(List.of("a"), triggers.stream().map(EventTrigger::getEventIdentifier).toList());
    }

}
