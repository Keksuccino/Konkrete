package de.keksuccino.persephone.config;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JsonConfigTest {

    @TempDir
    Path temporaryDirectory;

    @Test
    void writesCategorizedDefaultsAndReloadsTypedValues() throws IOException {
        Path file = this.getConfigFile();
        TestConfig config = new TestConfig(file);

        assertEquals(1, config.count.getValue());
        assertTrue(config.enabled.getValue());
        assertEquals(List.of("alpha", "beta"), config.names.getValue());

        JsonObject savedGeneral = this.readJson(file).getAsJsonObject("general");
        assertEquals(1, savedGeneral.get("count").getAsInt());
        assertTrue(savedGeneral.get("enabled").getAsBoolean());
        assertEquals(2, savedGeneral.getAsJsonArray("names").size());

        TestConfig reloadedConfig = new TestConfig(file);
        assertEquals(List.of("alpha", "beta"), reloadedConfig.names.getValue());
    }

    @Test
    void persistsSetUpdateResetAndRemoveOperations() throws IOException {
        Path file = this.getConfigFile();
        TestConfig config = new TestConfig(file);

        config.count.setValue(4).update(value -> value + 3);
        assertEquals(7, new TestConfig(file).count.getValue());

        config.count.resetToDefault();
        assertEquals(1, new TestConfig(file).count.getValue());

        config.count.remove();
        assertFalse(this.readJson(file).getAsJsonObject("general").has("count"));
        assertEquals(1, config.count.getValue());
    }

    @Test
    void supportsOptionalValuesWithoutWritingTheirFallback() throws IOException {
        Path file = this.getConfigFile();
        JsonConfig config = new JsonConfig(file);
        ConfigValue<Float> lastZoomLevel = config.optional("last_zoom_level", Float.class);

        assertEquals(0.25F, lastZoomLevel.getValueOrDefault(0.25F));
        assertNull(lastZoomLevel.getValueOrNull());
        assertFalse(Files.exists(file));

        lastZoomLevel.setValue(0.4F);
        JsonConfig reloadedConfig = new JsonConfig(file);
        assertEquals(0.4F, reloadedConfig.optional("last_zoom_level", Float.class).getValueOrDefault(0.25F));

        lastZoomLevel.remove();
        assertFalse(this.readJson(file).has("last_zoom_level"));
    }

    @Test
    void preservesUnknownValuesWhenSavingKnownValues() throws IOException {
        Path file = this.getConfigFile();
        Files.writeString(file, "{\n  \"future_section\": {\"future_value\": true},\n  \"general\": {\"count\": 5, \"unknown\": \"keep\"}\n}\n", StandardCharsets.UTF_8);

        TestConfig config = new TestConfig(file);
        config.count.setValue(6);

        JsonObject savedData = this.readJson(file);
        assertTrue(savedData.getAsJsonObject("future_section").get("future_value").getAsBoolean());
        assertEquals("keep", savedData.getAsJsonObject("general").get("unknown").getAsString());
    }

    @Test
    void reloadRefreshesCachedValuesAfterAnExternalChange() throws IOException {
        Path file = this.getConfigFile();
        TestConfig config = new TestConfig(file);
        Files.writeString(file, "{\n  \"general\": {\"count\": 12, \"enabled\": false, \"names\": [\"changed\"]}\n}\n", StandardCharsets.UTF_8);

        assertTrue(config.reload());

        assertEquals(12, config.count.getValue());
        assertFalse(config.enabled.getValue());
        assertEquals(List.of("changed"), config.names.getValue());
    }

    @Test
    void repairsMissingAndWrongTypedValuesWithDefaults() throws IOException {
        Path file = this.getConfigFile();
        Files.writeString(file, "{\n  \"general\": {\"count\": \"wrong\", \"enabled\": false}\n}\n", StandardCharsets.UTF_8);

        TestConfig config = new TestConfig(file);

        assertEquals(1, config.count.getValue());
        assertFalse(config.enabled.getValue());
        assertEquals(List.of("alpha", "beta"), config.names.getValue());
        JsonObject savedGeneral = this.readJson(file).getAsJsonObject("general");
        assertTrue(savedGeneral.get("count").getAsJsonPrimitive().isNumber());
        assertEquals(1, savedGeneral.get("count").getAsInt());
    }

    @Test
    void convertsEveryLegacyTypeAndDeletesTheLegacyFile() throws IOException {
        Path file = this.getConfigFile();
        Path legacyFile = this.getLegacyFile();
        Files.writeString(legacyFile, "//Legacy config\n##[numbers]\nI:integer = '7';\nL:long = '9000000000';\nD:double = '1.5';\nF:float = '0.4';\n\n##[other]\nB:enabled = 'false';\nS:message = 'hello\nworld';\n", StandardCharsets.UTF_8);

        JsonConfig config = new JsonConfig(file, legacyFile);
        ConfigSection numbers = config.section("numbers");
        ConfigSection other = config.section("other");

        assertEquals(7, numbers.optional("integer", Integer.class).getValue());
        assertEquals(9000000000L, numbers.optional("long", Long.class).getValue());
        assertEquals(1.5D, numbers.optional("double", Double.class).getValue());
        assertEquals(0.4F, numbers.optional("float", Float.class).getValue());
        assertFalse(other.optional("enabled", Boolean.class).getValue());
        assertEquals("hello\nworld", other.optional("message", String.class).getValue());
        assertTrue(Files.exists(file));
        assertFalse(Files.exists(legacyFile));
    }

    @Test
    void keepsLegacyValuesThatMovedToAnotherSectionEvenIfNobodySaves() throws IOException {
        Files.writeString(this.getLegacyFile(), "##[old]\nI:count = '9';\n", StandardCharsets.UTF_8);
        for (int start = 0; start < 2; start++) {
            JsonConfig config = new JsonConfig(this.getConfigFile(), this.getLegacyFile());
            assertEquals(9, config.section("new").option("count", 1).getValue(), "Start " + start);
        }
    }

    @Test
    void keepsLinksAndProtectedFiles() throws IOException {
        Path file = this.getConfigFile();
        Path linked = file.resolveSibling("linked.json");
        Files.writeString(linked, "{\"count\": 1}", StandardCharsets.UTF_8);
        try {
            Files.createSymbolicLink(file, linked);
        } catch (IOException | UnsupportedOperationException ex) {
            Assumptions.abort("Links are not allowed here");
        }
        ConfigValue<Integer> count = new JsonConfig(file, null).option("count", 1);

        count.setValue(2);

        assertTrue(Files.isSymbolicLink(file));
        assertTrue(Files.readString(linked).contains("2"));
        assertTrue(linked.toFile().setWritable(false));
        count.setValue(3);
        assertEquals(2, count.getValue());
        assertTrue(Files.readString(linked).contains("2"));
        assertTrue(linked.toFile().setWritable(true));
    }

    @Test
    void fillsDefaultsForVariablesMissingFromTheLegacyFile() throws IOException {
        Path file = this.getConfigFile();
        Path legacyFile = this.getLegacyFile();
        Files.writeString(legacyFile, "##[general]\nI:count = '8';\n", StandardCharsets.UTF_8);

        TestConfig config = new TestConfig(file, legacyFile);

        assertEquals(8, config.count.getValue());
        assertTrue(config.enabled.getValue());
        assertEquals(List.of("alpha", "beta"), config.names.getValue());
        assertFalse(Files.exists(legacyFile));
    }

    @Test
    void existingJsonTakesPrecedenceOverAStaleLegacyFile() throws IOException {
        Path file = this.getConfigFile();
        Path legacyFile = this.getLegacyFile();
        Files.writeString(file, "{\n  \"general\": {\"count\": 9}\n}\n", StandardCharsets.UTF_8);
        Files.writeString(legacyFile, "##[general]\nI:count = '3';\n", StandardCharsets.UTF_8);

        TestConfig config = new TestConfig(file, legacyFile);

        assertEquals(9, config.count.getValue());
        assertTrue(Files.exists(legacyFile));
    }

    @Test
    void refusesToOverwriteAnUnreadableLegacySource() throws IOException {
        Path file = this.getConfigFile();
        Path legacyFile = this.getLegacyFile();
        Files.createDirectory(legacyFile);

        TestConfig config = new TestConfig(file, legacyFile);

        assertEquals(1, config.count.getValue());
        assertFalse(Files.exists(file));
        assertTrue(Files.isDirectory(legacyFile));
        assertFalse(config.save());
    }

    @Test
    void convertsWhatIsReadableAndKeepsTheLegacyFileWhenAnyEntryCannotBeConverted() throws IOException {
        Path file = this.getConfigFile();
        Path legacyFile = this.getLegacyFile();
        Files.writeString(legacyFile, "##[general]\nI:count = '8';\nnot a legacy entry\n", StandardCharsets.UTF_8);

        TestConfig config = new TestConfig(file, legacyFile);
        assertEquals(8, config.count.getValue());
        config.enabled.setValue(false);

        assertTrue(Files.exists(legacyFile));
        TestConfig reloadedConfig = new TestConfig(file, legacyFile);
        assertEquals(8, reloadedConfig.count.getValue());
        assertFalse(reloadedConfig.enabled.getValue());
    }

    @Test
    void convertsLegacyFilesWithBrokenCharactersAndByteOrderMark() throws IOException {
        Path legacyFile = this.getLegacyFile();
        // An umlaut in the encoding of old Windows editors, which is invalid in UTF-8
        byte[] content = "\uFEFF##[general]\nS:title = 'M#ller';\nI:count = '8';\n".getBytes(StandardCharsets.UTF_8);
        for (int i = 0; i < content.length; i++) {
            if (i > 15 && content[i] == '#') content[i] = (byte) 0xFC;
        }
        Files.write(legacyFile, content);

        TestConfig config = new TestConfig(this.getConfigFile(), legacyFile);

        assertEquals(8, config.count.getValue());
        assertFalse(Files.exists(legacyFile));
    }

    @Test
    void findsLegacyValuesThatAreInAnotherCategoryNow() throws IOException {
        Path file = this.getConfigFile();
        Path legacyFile = this.getLegacyFile();
        Files.writeString(legacyFile, "##[old]\nI:count = '8';\n\n##[general]\nB:enabled = 'false';\n", StandardCharsets.UTF_8);

        assertEquals(8, new TestConfig(file, legacyFile).count.getValue());

        TestConfig reloadedConfig = new TestConfig(file, legacyFile);
        assertEquals(8, reloadedConfig.count.getValue());
        assertFalse(reloadedConfig.enabled.getValue());
    }

    @Test
    void legacyValuesNeverGetTakenAwayFromTheValueInTheirOwnCategory() throws IOException {
        Path legacyFile = this.getLegacyFile();
        Files.writeString(legacyFile, "##[general]\nB:enabled = 'false';\n", StandardCharsets.UTF_8);
        JsonConfig config = new JsonConfig(this.getConfigFile(), legacyFile);

        ConfigValue<Boolean> general = config.section("general").option("enabled", true);
        ConfigValue<Boolean> hud = config.section("hud").option("enabled", true);

        assertFalse(general.getValue());
        assertTrue(hud.getValue());
    }

    @Test
    void retriesAnUnsuccessfulWriteWhenTheSameValueIsSetAgain() throws IOException {
        Path blockedParent = this.temporaryDirectory.resolve("blocked_parent");
        Files.writeString(blockedParent, "not a directory", StandardCharsets.UTF_8);
        Path file = blockedParent.resolve("config.json");
        TestConfig config = new TestConfig(file);

        assertFalse(Files.exists(file));
        Files.delete(blockedParent);
        Files.createDirectory(blockedParent);
        config.count.setValue(1);

        assertEquals(1, new TestConfig(file).count.getValue());
    }

    @Test
    void savingKeepsValuesEditedInTheFileAfterLoading() throws IOException {
        Path file = this.getConfigFile();
        TestConfig config = new TestConfig(file);
        Files.writeString(file, "{\n  \"general\": {\"count\": 1, \"enabled\": false, \"names\": [\"edited\"]},\n  \"added\": {\"value\": 3}\n}\n", StandardCharsets.UTF_8);

        config.count.setValue(5);

        JsonObject savedData = this.readJson(file);
        assertEquals(5, savedData.getAsJsonObject("general").get("count").getAsInt());
        assertFalse(savedData.getAsJsonObject("general").get("enabled").getAsBoolean());
        assertEquals("edited", savedData.getAsJsonObject("general").getAsJsonArray("names").get(0).getAsString());
        assertEquals(3, savedData.getAsJsonObject("added").get("value").getAsInt());
    }

    @Test
    void removingAValueKeepsValuesEditedInTheFileAfterLoading() throws IOException {
        Path file = this.getConfigFile();
        TestConfig config = new TestConfig(file);
        Files.writeString(file, "{\n  \"general\": {\"count\": 1, \"enabled\": false, \"names\": []}\n}\n", StandardCharsets.UTF_8);

        config.count.remove();

        JsonObject savedGeneral = this.readJson(file).getAsJsonObject("general");
        assertFalse(savedGeneral.has("count"));
        assertFalse(savedGeneral.get("enabled").getAsBoolean());
        assertEquals(0, savedGeneral.getAsJsonArray("names").size());
    }

    @Test
    void instancesSharingAFileKeepEachOthersValues() throws IOException {
        Path file = this.getConfigFile();
        TestConfig config = new TestConfig(file);
        OtherSectionConfig otherConfig = new OtherSectionConfig(file);

        otherConfig.flag.setValue(true);
        config.count.setValue(8);
        otherConfig.flag.setValue(false);

        JsonObject savedData = this.readJson(file);
        assertEquals(8, savedData.getAsJsonObject("general").get("count").getAsInt());
        assertFalse(savedData.getAsJsonObject("other").get("flag").getAsBoolean());
        assertEquals(8, new TestConfig(file).count.getValue());
        assertFalse(new OtherSectionConfig(file).flag.getValue());
    }

    @Test
    void addingMissingDefaultsKeepsExistingValues() throws IOException {
        Path file = this.getConfigFile();
        TestConfig config = new TestConfig(file);
        config.count.setValue(4);

        new OtherSectionConfig(file);

        JsonObject savedData = this.readJson(file);
        assertEquals(4, savedData.getAsJsonObject("general").get("count").getAsInt());
        assertTrue(savedData.getAsJsonObject("other").get("flag").getAsBoolean());
    }

    @Test
    void savingRewritesTheWholeDocumentWhenTheFileWasDeleted() throws IOException {
        Path file = this.getConfigFile();
        TestConfig config = new TestConfig(file);
        Files.delete(file);

        config.count.setValue(2);

        JsonObject savedGeneral = this.readJson(file).getAsJsonObject("general");
        assertEquals(2, savedGeneral.get("count").getAsInt());
        assertTrue(savedGeneral.get("enabled").getAsBoolean());
        assertEquals(2, savedGeneral.getAsJsonArray("names").size());
    }

    @Test
    void savingRepairsAFileThatBecameUnreadable() throws IOException {
        Path file = this.getConfigFile();
        TestConfig config = new TestConfig(file);
        Files.writeString(file, "{ not json", StandardCharsets.UTF_8);

        config.count.setValue(3);

        JsonObject savedGeneral = this.readJson(file).getAsJsonObject("general");
        assertEquals(3, savedGeneral.get("count").getAsInt());
        assertTrue(savedGeneral.get("enabled").getAsBoolean());
        assertEquals(2, savedGeneral.getAsJsonArray("names").size());
    }

    @Test
    void damagedFilesGetABackupBeforeTheyGetReplaced() throws IOException {
        Path file = this.getConfigFile();
        String damagedText = "{\"general\": {\"count\": 5 \"enabled\": false}}";
        Files.writeString(file, damagedText, StandardCharsets.UTF_8);

        new TestConfig(file);

        assertEquals(1, this.readJson(file).getAsJsonObject("general").get("count").getAsInt());
        assertEquals(damagedText, Files.readString(this.temporaryDirectory.resolve("config_old.json"), StandardCharsets.UTF_8));
    }

    @Test
    void defaultsNeverReplaceValuesOfAFileThatGotReadableAgain() throws IOException {
        Path file = this.getConfigFile();
        Files.writeString(file, "{\"general\": {\"count\": 5 \"enabled\": false}}", StandardCharsets.UTF_8);
        JsonConfig config = new JsonConfig(file);
        ConfigValue<Integer> count = config.section("general").option("count", 1);
        ConfigValue<Boolean> enabled = config.section("general").option("enabled", true);
        ConfigValue<Integer> added = config.section("general").option("added", 3);

        Files.writeString(file, "{\"general\": {\"count\": 5, \"enabled\": false}}", StandardCharsets.UTF_8);
        count.setValue(7);

        assertTrue(enabled.getValue());
        JsonObject savedGeneral = this.readJson(file).getAsJsonObject("general");
        assertEquals(7, savedGeneral.get("count").getAsInt());
        assertFalse(savedGeneral.get("enabled").getAsBoolean());
        assertEquals(added.getValue(), savedGeneral.get("added").getAsInt());
    }

    @Test
    void savesChangesThatAreTooSmallForADouble() throws IOException {
        Path file = this.getConfigFile();
        Files.writeString(file, "{\"id\": 9007199254740993}", StandardCharsets.UTF_8);

        new JsonConfig(file).option("id", 0L).setValue(9007199254740992L);

        assertEquals(9007199254740992L, new JsonConfig(file).option("id", 0L).getValue());
    }

    @Test
    void savesListsThatGotModifiedWithoutReplacingThem() {
        Type listType = new TypeToken<List<String>>() { }.getType();
        ConfigValue<List<String>> names = new JsonConfig(this.getConfigFile()).option("names", listType, List.of());
        List<String> list = new ArrayList<>(List.of("first"));
        names.setValue(list);

        list.add("second");
        names.setValue(list);

        assertEquals(List.of("first", "second"), new JsonConfig(this.getConfigFile()).option("names", listType, List.<String>of()).getValue());
    }

    @Test
    void rejectsDefaultsThatDoNotTellTheirWholeType() {
        JsonConfig config = new JsonConfig(this.getConfigFile());

        for (Object defaultValue : new Object[]{List.of(), List.of("a", "b"), new ArrayList<>(List.of(1)), Map.of("a", 1), Optional.of(1), new List<?>[0][0]}) {
            assertThrows(IllegalArgumentException.class, () -> config.option("value", defaultValue));
            assertThrows(IllegalArgumentException.class, () -> config.section("section").option("value", defaultValue));
        }

        assertEquals(List.of(), config.getRegisteredValues());
    }

    @Test
    void rejectsDefaultsThatCanOnlyGetWritten() {
        JsonConfig config = new JsonConfig(this.getConfigFile());

        assertThrows(IllegalArgumentException.class, () -> config.option("value", new WriteOnlyNumbers(1)));
        assertThrows(IllegalArgumentException.class, () -> config.option("value", CharSequence.class, "text"));

        assertEquals(List.of(), config.getRegisteredValues());
    }

    @Test
    void savesAllValuesOfEnumsWithOwnMethods() {
        new JsonConfig(this.getConfigFile()).option("animal", Animal.CAT).setValue(Animal.DOG);

        assertEquals(Animal.DOG, new JsonConfig(this.getConfigFile()).option("animal", Animal.CAT).getValue());
    }

    @Test
    void savesArraysAndListsWithAFixedType() {
        JsonConfig config = new JsonConfig(this.getConfigFile());
        config.option("array", new String[0]).setValue(new String[]{"a", "b"});
        Numbers numbers = new Numbers();
        numbers.addAll(List.of(1, 2));
        config.option("numbers", new Numbers()).setValue(numbers);

        JsonConfig reloadedConfig = new JsonConfig(this.getConfigFile());
        assertArrayEquals(new String[]{"a", "b"}, reloadedConfig.option("array", new String[0]).getValue());
        assertEquals(numbers, reloadedConfig.option("numbers", new Numbers()).getValue());
    }

    @Test
    void reloadDiscardsChangesThatCouldNotBeSaved() throws IOException {
        Path blockedParent = this.temporaryDirectory.resolve("blocked_parent");
        Files.writeString(blockedParent, "not a directory", StandardCharsets.UTF_8);
        Path file = blockedParent.resolve("config.json");
        TestConfig config = new TestConfig(file);
        Files.delete(blockedParent);
        Files.createDirectory(blockedParent);
        Files.writeString(file, "{\n  \"general\": {\"count\": 6, \"enabled\": false, \"names\": []}\n}\n", StandardCharsets.UTF_8);

        assertTrue(config.reload());
        config.enabled.setValue(true);

        JsonObject savedGeneral = this.readJson(file).getAsJsonObject("general");
        assertEquals(6, savedGeneral.get("count").getAsInt());
        assertTrue(savedGeneral.get("enabled").getAsBoolean());
        assertEquals(0, savedGeneral.getAsJsonArray("names").size());
    }

    @Test
    void rejectsDuplicateDefinitions() {
        JsonConfig config = new JsonConfig(this.getConfigFile());
        config.option("value", 1);

        assertThrows(IllegalArgumentException.class, () -> config.option("value", 2));
    }

    private Path getConfigFile() {
        return this.temporaryDirectory.resolve("config.json");
    }

    private Path getLegacyFile() {
        return this.temporaryDirectory.resolve("config.txt");
    }

    private JsonObject readJson(Path file) throws IOException {
        return JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
    }

    private enum Animal {

        CAT {
            @Override
            String getSound() {
                return "meow";
            }
        },
        DOG {
            @Override
            String getSound() {
                return "woof";
            }
        };

        abstract String getSound();

    }

    private static final class Numbers extends ArrayList<Integer> {
    }

    private static final class WriteOnlyNumbers extends ArrayList<Integer> {

        private WriteOnlyNumbers(int number) {
            this.add(number);
        }

    }

    private static final class TestConfig extends JsonConfig {

        private final ConfigSection general = this.section("general");

        private final ConfigValue<Integer> count = this.general.option("count", 1);
        private final ConfigValue<Boolean> enabled = this.general.option("enabled", true);
        private final ConfigValue<List<String>> names = this.general.option("names", new TypeToken<List<String>>() { }.getType(), List.of("alpha", "beta"));

        private TestConfig(Path file) {
            this(file, null);
        }

        private TestConfig(Path file, Path legacyFile) {
            super(file, legacyFile);
            this.save();
        }

    }

    private static final class OtherSectionConfig extends JsonConfig {

        private final ConfigSection other = this.section("other");

        private final ConfigValue<Boolean> flag = this.other.option("flag", true);

        private OtherSectionConfig(Path file) {
            super(file);
            this.save();
        }

    }

}
