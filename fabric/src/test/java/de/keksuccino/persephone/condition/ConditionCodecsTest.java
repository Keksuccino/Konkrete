package de.keksuccino.persephone.condition;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class ConditionCodecsTest {

    @Test
    void groupsSurviveSavingAndLoading() {
        ConditionGroup group = ConditionGroup.anyOf(TestConditions.met().negate(), ConditionGroup.noneOf(TestConditions.notMet(), ConditionGroup.EMPTY)).withName("Some \"name\"");
        assertEquals(group, ConditionGroup.fromJson(group.toJson()));
        Tag nbt = ConditionGroup.CODEC.encodeStart(NbtOps.INSTANCE, group).getOrThrow();
        assertEquals(group, ConditionGroup.CODEC.parse(NbtOps.INSTANCE, nbt).getOrThrow());
        assertEquals(group, ConditionGroup.PROPERTY_CODEC.decode(ConditionGroup.PROPERTY_CODEC.encode(group)));
    }

    /** Files of users have this format, so this test must never change, except for new things in the format. */
    @Test
    void formatStaysTheSame() {
        String json = """
                {"mode":"any","name":"Name","conditions":[
                  {"condition":"persephone_test_result","params":{"result":"true"},"negated":true,"mod":"persephone_test","id":"some-id"},
                  {"conditions":[]}
                ]}""";
        ConditionGroup group = ConditionGroup.fromJson(json);
        assertEquals(ConditionGroup.Mode.ANY, group.getMode());
        assertEquals("Name", group.getName());
        ConditionInstance instance = assertInstanceOf(ConditionInstance.class, group.getNodes().getFirst());
        assertEquals("some-id", instance.getIdentifier());
        assertTrue(instance.isNegated());
        assertEquals("true", instance.getValue("result"));
        assertEquals(ConditionGroup.Mode.ALL, assertInstanceOf(ConditionGroup.class, group.getNodes().getLast()).getMode());
        assertEquals(JsonParser.parseString(json), JsonParser.parseString(group.toJson()));
    }

    @Test
    void readsSingleConditionsAndLists() {
        assertEquals(1, ConditionGroup.fromJson("{\"condition\":\"persephone_test_result\"}").getNodes().size());
        ConditionGroup list = ConditionGroup.fromJson("[{\"condition\":\"persephone_test_result\"},{\"mode\":\"any\",\"conditions\":[]}]");
        assertEquals(ConditionGroup.Mode.ALL, list.getMode());
        assertEquals(2, list.getNodes().size());
    }

    @Test
    void readsNumbersAndBooleansAsText() {
        ConditionInstance instance = ConditionGroup.fromJson("{\"condition\":\"persephone_test_result\",\"params\":{\"result\":true,\"key\":10}}").getAllInstances().getFirst();
        assertEquals("true", instance.getValue("result"));
        assertEquals("10", instance.getValue("key"));
    }

    /** NBT has no booleans, and writes numbers in its own way. */
    @Test
    void readsNumbersInNbt() {
        CompoundTag params = new CompoundTag();
        params.putInt("key", 10);
        CompoundTag condition = new CompoundTag();
        condition.putString("condition", TestConditions.RESULT);
        condition.put("params", params);
        assertEquals("10", ConditionGroup.CODEC.parse(NbtOps.INSTANCE, condition).getOrThrow().getAllInstances().getFirst().getValue("key"));
    }

    @Test
    void unknownFieldsGetIgnored() {
        ConditionGroup group = ConditionGroup.fromJson("{\"conditions\":[{\"condition\":\"persephone_test_result\",\"negate\":true}],\"color\":5}");
        assertFalse(group.getAllInstances().getFirst().isNegated());
    }

    @Test
    void tooManyNestedGroupsAreAnErrorAndNoCrash() {
        for (int depth : new int[] {ConditionGroup.MAX_DEPTH, ConditionGroup.MAX_DEPTH + 1, 100}) {
            String json = "{\"conditions\":[".repeat(depth) + "{\"condition\":\"persephone_test_result\"}" + "]}".repeat(depth);
            if (depth <= ConditionGroup.MAX_DEPTH) {
                assertEquals(1, ConditionGroup.fromJson(ConditionGroup.fromJson(json).toJson()).getAllInstances().size());
            } else {
                assertThrows(IllegalArgumentException.class, () -> ConditionGroup.fromJson(json));
            }
        }
    }

    @Test
    void unknownConditionsStayTheSame() {
        String json = "{\"mode\":\"all\",\"conditions\":[{\"condition\":\"Some Old:Name\",\"params\":{\"a\":\"b\"},\"mod\":\"missing_mod\",\"id\":\"x\"}]}";
        assertEquals(JsonParser.parseString(json).getAsJsonObject().get("conditions"), JsonParser.parseString(ConditionGroup.fromJson(json).toJson()).getAsJsonObject().get("conditions"));
    }

    @Test
    void brokenFilesFailWithAnError() {
        for (String json : List.of("", "{", "5", "{}", "{\"mode\":\"some\",\"conditions\":[]}", "{\"conditions\":[{}]}", "{\"condition\":\"a\",\"params\":{\"b\":{}}}", "{\"condition\":\"a\",\"negated\":\"maybe\"}")) {
            assertThrows(IllegalArgumentException.class, () -> ConditionGroup.fromJson(json), json);
            assertNull(ConditionGroup.PROPERTY_CODEC.decode(json));
        }
    }

    /** With only a part of the conditions, a group could be met when it never should be. */
    @Test
    void brokenConditionsNeverLoadPartly() {
        for (String json : List.of("{\"mode\":\"some\",\"conditions\":[]}", "{\"conditions\":[{\"condition\":\"a\"},{}]}", "[{\"condition\":\"a\"},{}]", "{\"conditions\":[{\"mode\":\"some\",\"conditions\":[]}]}", "{\"condition\":\"a\",\"negated\":\"maybe\"}")) {
            assertEquals(Optional.empty(), ConditionGroup.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).resultOrPartial(), json);
        }
        assertEquals(Optional.empty(), ConditionInstance.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("{\"condition\":\"a\",\"params\":{\"b\":{}}}")).resultOrPartial());
    }

}
