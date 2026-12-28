package de.keksuccino.persephone.placeholder.placeholders.nbt;

import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientEntitySelectorTest {

    private static final Vec3 PLAYER_POSITION = new Vec3(10.0D, 64.0D, -20.0D);

    // ---------------------------------------- Random Selectors ----------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {"@r", " @r ", "@r[limit=2]", "@e[sort=random]", "@a[name=Steve,sort=RANDOM]", "@p[sort=random]", "@e[sort=nearest,sort=random]", "@s[sort=random]"})
    void randomSelectorsFindAnotherEntityEveryTime(String selector) {
        ClientNbtPlaceholder placeholder = new ClientNbtPlaceholder();

        assertTrue(ClientEntitySelector.parse(selector).isRandom());
        assertTrue(placeholder.isEvaluatedPerOccurrence(createPlaceholder("entity", selector)));
        assertTrue(placeholder.isEvaluatedPerOccurrence(createPlaceholder("ENTITY", selector)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"@s", "@p", "@a", "@e", "@e[sort=nearest]", "@r[sort=furthest]", "@e[sort=random,sort=arbitrary]", "@e[sort=unknown_order]", "Steve", "", "@x", "@x[sort=random]"})
    void otherSelectorsAlwaysFindTheSameEntity(String selector) {
        assertFalse(ClientEntitySelector.parse(selector).isRandom());
        assertFalse(new ClientNbtPlaceholder().isEvaluatedPerOccurrence(createPlaceholder("entity", selector)));
    }

    @Test
    void onlyEntitiesCanBeRandom() {
        ClientNbtPlaceholder placeholder = new ClientNbtPlaceholder();

        assertFalse(placeholder.isEvaluatedPerOccurrence(createPlaceholder("block", "@r")));
        assertFalse(placeholder.isEvaluatedPerOccurrence(createPlaceholder("", "@r")));
        assertFalse(placeholder.isEvaluatedPerOccurrence(createPlaceholder(null, "@r")));
        assertFalse(placeholder.isEvaluatedPerOccurrence(createPlaceholder("entity", null)));
    }

    // ---------------------------------------- Options ----------------------------------------

    @Test
    void optionsGetSplitOutsideOfQuotesAndBrackets() {
        assertEquals(List.of("type=cow", " name=a,b", "tag=x"), ClientEntitySelector.splitOptions("type=cow, name=\"a,b\",tag=x"));
        assertEquals(List.of("scores={a=1,b=2}", "limit=1"), ClientEntitySelector.splitOptions("scores={a=1,b=2},limit=1"));
        assertEquals(List.of("name=it's", "tag=a\"b"), ClientEntitySelector.splitOptions("name=\"it's\",tag='a\\\"b'"));
        assertEquals(List.of("name=a,b"), ClientEntitySelector.splitOptions("name=a\\,b"));
        assertEquals(List.of(""), ClientEntitySelector.splitOptions(""));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "@e | 10 | 64 | -20",
            "@e[x=5,y=6.5,z=-7] | 5 | 6.5 | -7",
            "@e[x=~5,y=~,z=~-1.5] | 15 | 64 | -21.5",
            "@e[x=,y=abc,z=~abc] | 10 | 64 | -20",
            "@e[x=5,x=abc] | 10 | 64 | -20",
            "@e[X = 5 | 5 | 64 | -20"
    })
    void coordinatesStartAtThePlayer(String selector, double x, double y, double z) {
        assertEquals(new Vec3(x, y, z), ClientEntitySelector.parse(selector).getOrigin(PLAYER_POSITION));
    }

    @Test
    void boxesAreOneBlockLargerLikeInCommands() {
        assertNull(ClientEntitySelector.parse("@e[x=5]").getBox(PLAYER_POSITION));
        assertNull(ClientEntitySelector.parse("@e[dx=abc]").getBox(PLAYER_POSITION));
        assertEquals(new AABB(10.0D, 64.0D, -20.0D, 14.0D, 65.0D, -19.0D), ClientEntitySelector.parse("@e[dx=3]").getBox(PLAYER_POSITION));
        assertEquals(new AABB(8.0D, 64.0D, -20.0D, 11.0D, 69.0D, -19.0D), ClientEntitySelector.parse("@e[dx=-2,dy=4,dz=0]").getBox(PLAYER_POSITION));
    }

    @NotNull
    private static DeserializedPlaceholderString createPlaceholder(@Nullable String source, @Nullable String selector) {
        Map<String, String> values = new HashMap<>();
        if (source != null) values.put("source_type", source);
        if (selector != null) values.put("entity_selector", selector);
        return DeserializedPlaceholderString.build("nbt_data_get", values);
    }

}
