package de.keksuccino.persephone.hud.file;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HudFilesTest {

    private static final String CLOCK = SampleHud.Clock.class.getName();
    private static final String DRAW = "(Ljava/lang/Object;)V";

    @TempDir
    private Path config;

    /** The dollar sign stands for the class of the sample. */
    @NotNull
    private static String complete(@NotNull String json) {
        return json.replace("$#", SampleHud.class.getName() + "#").replace("$.", SampleHud.class.getName() + ".");
    }

    /** Loads a file with these parts for the mod {@code sample}. */
    @NotNull
    private HudFiles load(@NotNull String parts) throws IOException {
        Path file = this.config.resolve("persephone/hud/sample.json");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "{ \"parts\": " + complete(parts) + " }");
        return new HudFiles(new SampleHud.Mods(this.config));
    }

    /** How many problems a file has, and if it can get used at all. */
    private static int countProblems(@NotNull String json) throws IOException {
        HudFileProblems problems = new HudFileProblems();
        HudFile file = HudFileReader.read("sample", "test", new StringReader(complete(json)), problems);
        if (file == null) return -1;
        new HudFileChecker(new ModClasses(new SampleHud.Mods(Path.of("missing"))), problems).check(file);
        return problems.getAll().size();
    }

    @Nullable
    private static String findPart(@NotNull HudFiles files, @NotNull Class<?> type, @NotNull String method) {
        HudFilePart part = files.getPartOfMethod(type.getName(), method, DRAW);
        return (part != null) ? part.createId(null) : null;
    }

    @Test
    void shortAndLongFormWork() throws IOException {
        HudFiles files = this.load("{ \"clock\": \"$.Clock#draw\", \"all\": { \"drawn_by\": [\"$#drawAll\", \"sample:layer\", \"gone.Class#draw\"], \"parent\": \"clock\", \"renamed_from\": \"old\" } } // Comment\n");
        assertEquals("sample:clock", findPart(files, SampleHud.Clock.class, "draw"));
        assertNull(findPart(files, SampleHud.Clock.class, "getId"));
        HudFilePart all = files.getPartOfLayer("sample:layer");
        assertNotNull(all);
        assertEquals("sample:clock", all.parent());
        assertEquals(List.of("sample:old"), all.oldIds());
        assertEquals(1, all.methods().size());
    }

    @Test
    void methodsOfSuperClassesCountAndTheClosestOneWins() throws IOException {
        HudFiles files = this.load("{ \"any\": \"$.Module#draw\", \"clock\": \"$.Clock#draw\" }");
        assertEquals("sample:any", findPart(files, SampleHud.Radar.class, "draw"));
        assertEquals("sample:clock", findPart(files, SampleHud.Clock.class, "draw"));
        assertEquals("sample:clock", findPart(files, SampleHud.BigClock.class, "draw"));
        assertNull(findPart(files, HudFilesTest.class, "draw"));
    }

    @Test
    void valuesBecomeIds() throws IOException {
        HudFilePart part = this.load("{ \"modules/*\": { \"drawn_by\": \"$.Module#draw\", \"one_per\": \"this.getId()\", \"name\": \"this.name\" } }").getPartOfMethod(CLOCK, "draw", DRAW);
        assertNotNull(part);
        SampleHud.Clock clock = new SampleHud.Clock();
        assertEquals("sample:modules/my_clock_", part.createId(part.onePer().getName(clock)));
        assertEquals("The Clock", part.nameSource().evaluate(clock));
        assertEquals("sample:modules/radar", part.createId("sample:radar"));
        assertEquals("sample:modules/other/radar", part.createId("other:radar"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{ \"parts\": { \"a\": \"$.Clock#drw\" } }",
            "{ \"parts\": { \"a\": \"$.Clok#draw\" } }",
            "{ \"parts\": { \"a\": \"$.Clock\" } }",
            "{ \"parts\": { \"a\": \"$.Clock#lambda$draw$0\" } }",
            "{ \"parts\": { \"a\": \"$.Clock#draw(int)\" } }",
            "{ \"parts\": { \"A b\": \"$.Clock#draw\" } }",
            "{ \"parts\": { \"a\": \"$.Clock#draw\", \"b\": \"$.Clock#draw\" } }",
            "{ \"parts\": { \"a\": { \"drawn_by\": \"$.Clock#draw\", \"one_per\": \"this.getId()\" } } }",
            "{ \"parts\": { \"*\": \"$.Clock#draw\" } }",
            "{ \"parts\": { \"*\": { \"drawn_by\": \"$.Clock#draw\", \"one_per\": \"this.getID()\" } } }",
            "{ \"parts\": { \"*\": { \"drawn_by\": \"$.Clock#draw\", \"one_per\": \"arg2\" } } }",
            "{ \"parts\": { \"*\": { \"drawn_by\": \"$#drawAll\", \"one_per\": \"this.id\" } } }",
            "{ \"parts\": { \"a\": { \"drawn_by\": \"$.Clock#draw\", \"parent\": \"b\" } } }",
            "{ \"parts\": { \"a\": { \"drawn_by\": \"$.Clock#draw\", \"parent\": \"minecraft:food_bar\" } } }",
            "{ \"parts\": { \"a\": { \"drawn_by\": \"$.Clock#draw\", \"parents\": \"minecraft:food\" } } }",
            "{ \"parts\": { \"a\": \"$.Clock#draw\" }, \"listener\": \"$#drawAll\" }"
    })
    void everyMistakeGetsReportedOnce(String json) throws IOException {
        assertEquals(1, countProblems(json), json);
    }

    @Test
    void correctFileHasNoProblems() throws IOException {
        assertEquals(0, countProblems("{ \"$schema\": \"x\", \"format\": 1, \"listener\": \"$#onChange\", \"parts\": { \"a\": { \"drawn_by\": \"$.Clock#draw(Object)\", \"parent\": \"minecraft:food\" }, \"b\": { \"drawn_by\": \"$#drawAll\", \"replaces\": \"minecraft:effects\" } } }"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{", "[]", "{}", "{ \"format\": 2, \"parts\": {} }"})
    void brokenFilesAreUnusable(String json) throws IOException {
        assertEquals(-1, countProblems(json));
    }

    @Test
    void suggestsTheClosestWord() {
        assertTrue(Spelling.suggest("renderIcn", List.of("render", "renderIcon", "tick")).contains("'renderIcon'"));
        assertFalse(Spelling.suggest("minimap", List.of("render", "tick")).contains("'"));
    }

}
