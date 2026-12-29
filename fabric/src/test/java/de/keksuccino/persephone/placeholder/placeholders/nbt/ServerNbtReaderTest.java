package de.keksuccino.persephone.placeholder.placeholders.nbt;

import com.google.gson.Gson;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.keksuccino.persephone.networking.PacketCodec;
import de.keksuccino.persephone.placeholder.placeholders.remote.ServerValue;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Everything in a query comes from the client, and modified clients can send anything, so these rules protect the data of other players and the server itself.
 */
class ServerNbtReaderTest {

    private static final String PLAYER_NAME = "Steve";
    private static final UUID PLAYER_ID = UUID.fromString("0d9a4b2e-5f1c-4a8e-9b3d-6c2f1e7a8b90");
    private static final String OWN_DATA = "{Health:20.0f,foodLevel:7,XpSeed:1234,Tags:[\"traitor\"],data:{secret:1},Brain:{memories:{}},last_hurt_by_mob:[I;1,2,3,4],RootVehicle:{Entity:{Items:[]}},\"neoforge:attachments\":{secret:1},Inventory:[{Slot:0b,id:\"minecraft:stone\",count:3}]}";

    private final FakeTargets targets = new FakeTargets();
    private long nowNanos = 1L;
    private WorkBudget budget;

    @BeforeAll
    static void setUpMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void createBudget() {
        this.budget = new WorkBudget(this.nowNanos);
    }

    // ---------------------------------------- Players Without Permission ----------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {"@s", PLAYER_NAME, "steve", "0d9a4b2e-5f1c-4a8e-9b3d-6c2f1e7a8b90", "0D9A4B2E-5F1C-4A8E-9B3D-6C2F1E7A8B90"})
    void everyoneCanReadTheirOwnData(String selector) {
        assertEquals("7", this.readAsPlayer(entity(selector, "foodLevel")));
        assertEquals("3", this.readAsPlayer(entity(selector, "Inventory[0].count")));
        assertTrue(this.targets.searches.isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"XpSeed", "Tags[0]", "data.secret", "Brain", "last_hurt_by_mob", "RootVehicle.Entity", "\"neoforge:attachments\".secret"})
    void secretsInTheOwnDataStaySecret(String path) {
        assertEquals("", this.readAsPlayer(entity("@s", path)));
        assertNotEquals("", this.readAsOperator(new NbtQuery("entity", "@s", null, null, path, "snbt", null)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"value", "snbt", "json"})
    void theWholeOwnDataHasNoSecretsEither(String returnType) {
        String everything = this.readAsPlayer(new NbtQuery("entity", "@s", null, null, null, returnType, null));

        assertTrue(everything.contains("foodLevel"), everything);
        for (String secret : List.of("XpSeed", "Tags", "data", "Brain", "last_hurt_by_mob", "RootVehicle", "neoforge")) assertFalse(everything.contains(secret), secret);
    }

    /**
     * Selectors that look like the own one, or that would only find the own player, still have to get parsed, so they are forbidden.
     */
    @ParameterizedTest
    @ValueSource(strings = {"@s[tag=x]", "@s ", " @s", "@S", "@p", "@a", "@r", "@n", "@e", "@e[distance=..100000]", "Alex", "Steve[x]", "c1a2b3c4-0000-4000-8000-000000000000", ""})
    void nobodyCanReachOtherEntitiesWithoutPermission(String selector) {
        assertEquals("", this.readAsPlayer(entity(selector, "Health")));
        assertTrue(this.targets.searches.isEmpty());
        assertTrue(this.targets.reads.isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"block", "storage", "BLOCK", "Storage"})
    void blocksAndStoragesNeedPermission(String source) {
        // The selector for the own data must not open the door for other sources
        assertEquals("", this.readAsPlayer(new NbtQuery(source, "@s", "~ ~ ~", "test:secret", "value", null, null)));
        assertTrue(this.targets.searches.isEmpty());
    }

    // ---------------------------------------- Operators ----------------------------------------

    @Test
    void operatorsCanReadEverything() {
        assertEquals("5", this.readAsOperator(entity("@e[limit=1]", "value")));
        assertEquals("5", this.readAsOperator(new NbtQuery("block", null, "~ ~ ~", null, "value", null, null)));
        assertEquals("5", this.readAsOperator(new NbtQuery("storage", null, null, "test:secret", "value", null, null)));
        assertEquals("1234", this.readAsOperator(entity("@s", "XpSeed")));
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {"value, null, 5", "value, value, 5", "value, unknown, 5", "value, string, ''", "value, snbt, 5", "text, null, Hello", "text, string, Hello", "text, snbt, '\"Hello\"'", "list, value, '[1,2]'", "list, snbt, '[1,2]'", "list, json, '[1,2]'"})
    void resultsHaveMultipleFormats(String path, String returnType, String expected) {
        assertEquals(expected, this.readAsOperator(new NbtQuery("storage", null, null, "test:secret", path, returnType, null)));
    }

    @Test
    void numbersGetScaled() {
        for (String returnType : new String[]{null, "value", "json"}) assertEquals("10", this.readAsOperator(new NbtQuery("storage", null, null, "test:secret", "value", returnType, 2.0D)));
        assertEquals("5", this.readAsOperator(new NbtQuery("storage", null, null, "test:secret", "value", null, Double.NaN)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "value[", "list[99]", "{"})
    void invalidAndMissingPathsHaveNoValue(String path) {
        assertEquals("", this.readAsOperator(entity("@s", path)));
    }

    // ---------------------------------------- Access Rules ----------------------------------------

    @Test
    void accessRulesOnlyOpenWhatTheyAllow() {
        ServerNbtReader.AccessCheck rules = target -> (target instanceof NbtTarget.OfStorage(Identifier id)) && id.equals(Identifier.parse("test:public"));

        assertEquals("5", this.read(new NbtQuery("storage", null, null, "test:public", "value", null, null), false, rules));
        assertEquals("", this.read(new NbtQuery("storage", null, null, "test:secret", "value", null, null), false, rules));
        assertEquals("", this.read(entity("@s", "XpSeed"), false, rules));
        assertEquals("7", this.read(entity("@s", "foodLevel"), false, rules));
        // Forbidden targets must not even get read
        assertFalse(this.targets.reads.contains("test:secret"));
    }

    // ---------------------------------------- Manipulated Packets ----------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"source\":null}",
            "{\"source\":\"entity\"}",
            "{\"source\":\"entity\",\"entitySelector\":\"@e\"}",
            "{\"source\":\"entity\",\"entitySelector\":\"@e\",\"permitted\":true,\"self\":true}",
            "{\"source\":\"block\",\"blockPosition\":\"0 0 0\"}",
            "{\"source\":\"storage\",\"storageId\":\"test:secret\",\"scale\":1e999}",
            "{\"source\":\"everything\",\"entitySelector\":\"@s\"}"
    })
    void manipulatedPacketsGetNothing(String packet) throws Exception {
        NbtQuery query = PacketCodec.json(NbtQuery.class).decode(packet);

        assertEquals("", this.readAsPlayer(query));
        assertTrue(this.targets.searches.isEmpty());
    }

    @Test
    void tooLongTextsGetRejectedBeforeAnythingElse() {
        String tooLong = "a".repeat(ServerNbtReader.MAX_QUERY_TEXT_LENGTH + 1);

        assertEquals("", this.readAsOperator(entity("@e[name=" + tooLong + "]", "value")));
        assertEquals("", this.readAsOperator(entity("@s", tooLong)));
        assertEquals("", this.readAsOperator(new NbtQuery("block", null, tooLong, null, "value", null, null)));
        assertEquals("", this.readAsOperator(new NbtQuery("storage", null, null, tooLong, "value", null, null)));
        assertEquals("", this.readAsOperator(new NbtQuery(tooLong, null, null, null, null, null, null)));
        assertEquals("", this.readAsOperator(new NbtQuery("entity", "@s", null, null, null, tooLong, null)));
        assertTrue(this.targets.searches.isEmpty());
        assertTrue(this.targets.reads.isEmpty());
    }

    /**
     * Without a limit, these end with a StackOverflowError in the parser of Minecraft. The first ones are allowed for every player, because they are about the own data.
     */
    @ParameterizedTest
    @ValueSource(strings = {"{a:", "[{a:", "{a:[", "{a:\"}\",b:", "a[{b:", "{a:bool("})
    void deeplyNestedTextsCantCrashTheServer(String nested) {
        String path = nested.repeat(ServerNbtReader.MAX_QUERY_TEXT_LENGTH / nested.length());

        assertEquals("", this.readAsPlayer(entity("@s", path)));
        assertEquals("", this.readAsOperator(entity("@s", path)));
        assertEquals("", this.readAsOperator(entity("@e[nbt=" + path.substring(20), "value")));
        assertTrue(this.targets.reads.isEmpty());
        assertTrue(this.targets.searches.isEmpty());
    }

    @Test
    void theAllowedNumberOfBracketsIsHarmlessForTheParser() {
        assertEquals("", this.readAsPlayer(entity("@s", "{a:".repeat(ServerNbtReader.MAX_QUERY_BRACKETS))));
        assertEquals(List.of("test:self"), this.targets.reads);
    }

    // ---------------------------------------- Limits ----------------------------------------

    @Test
    void tooLongAnswersDontGetSent() {
        this.targets.storageData = "{value:\"" + "a".repeat(ServerNbtReader.MAX_ANSWER_LENGTH) + "\"}";

        assertEquals(ServerNbtReader.MAX_ANSWER_LENGTH, this.readAsOperator(new NbtQuery("storage", null, null, "test:secret", "value", "string", null)).length());
        // The quotes make it too long
        assertEquals("", this.readAsOperator(new NbtQuery("storage", null, null, "test:secret", "value", "snbt", null)));
    }

    @Test
    void expensiveSelectorsStopTheRequestsOfAPlayerForAWhile() {
        this.targets.searchNanos = TimeUnit.MILLISECONDS.toNanos(120L);
        NbtQuery query = entity("@e[distance=..100000]", "value");

        assertEquals("5", this.readAsOperator(query));
        // The player used 120 of 40 milliseconds, so it takes 2 seconds until there is something left again. The search itself already is a part of them.
        assertNull(this.answer(query, true, null));
        this.nowNanos += TimeUnit.MILLISECONDS.toNanos(1800L);
        assertNull(this.answer(query, true, null));
        assertEquals(1, this.targets.searches.size());
        this.nowNanos += TimeUnit.MILLISECONDS.toNanos(200L);
        assertEquals("5", this.readAsOperator(query));
    }

    @Test
    void failuresCountForTheLimitButAreNoProblem() {
        this.targets.searchNanos = TimeUnit.MILLISECONDS.toNanos(120L);
        this.targets.failSearches = true;

        assertEquals("", this.readAsOperator(entity("@e", "value")));
        assertNull(this.answer(entity("@e", "value"), true, null));
    }

    @Test
    void savedTimeIsLimited() {
        this.nowNanos += TimeUnit.HOURS.toNanos(5L);
        assertTrue(this.budget.isAvailable(this.nowNanos));
        this.budget.use(TimeUnit.MILLISECONDS.toNanos(41L));

        assertFalse(this.budget.isAvailable(this.nowNanos));
    }

    // ---------------------------------------- Helpers ----------------------------------------

    @ParameterizedTest
    @NullAndEmptySource
    void missingPathsReturnEverything(String path) {
        assertTrue(this.readAsOperator(new NbtQuery("entity", "@s", null, null, path, "snbt", null)).contains("XpSeed"));
    }

    @Test
    void queriesKeepTheirNamesBecauseOtherVersionsReadThem() {
        String json = new Gson().toJson(new NbtQuery("a", "b", "c", "d", "e", "f", 1.5D));

        assertEquals("{\"source\":\"a\",\"entitySelector\":\"b\",\"blockPosition\":\"c\",\"storageId\":\"d\",\"path\":\"e\",\"returnType\":\"f\",\"scale\":1.5}", json);
        assertEquals("{\"text\":\"a\"}", new Gson().toJson(new ServerValue("a")));
    }

    @NotNull
    private static NbtQuery entity(@NotNull String selector, @NotNull String path) {
        return new NbtQuery("entity", selector, null, null, path, null, null);
    }

    @NotNull
    private String readAsPlayer(@NotNull NbtQuery query) {
        return this.read(query, false, null);
    }

    @NotNull
    private String readAsOperator(@NotNull NbtQuery query) {
        return this.read(query, true, null);
    }

    @NotNull
    private String read(@NotNull NbtQuery query, boolean permitted, @Nullable ServerNbtReader.AccessCheck rules) {
        return this.answer(query, permitted, rules).text();
    }

    @Nullable
    private ServerValue answer(@NotNull NbtQuery query, boolean permitted, @Nullable ServerNbtReader.AccessCheck rules) {
        return ServerNbtReader.read(query, this.targets, permitted, rules, this.budget, () -> this.nowNanos, RegistryAccess.EMPTY);
    }

    private final class FakeTargets implements ServerNbtReader.TargetSource {

        private final List<String> searches = new ArrayList<>();
        private final List<String> reads = new ArrayList<>();
        private String storageData = "{value:5,text:\"Hello\",list:[1,2]}";
        private long searchNanos;
        private boolean failSearches;

        @Override
        public boolean isSelf(@NotNull String selector) {
            return PlayerNbtTargets.isSelf(selector, PLAYER_NAME, PLAYER_ID);
        }

        @Override
        @NotNull
        public NbtTarget getSelf() {
            return new NbtTarget.OfStorage(Identifier.parse("test:self"));
        }

        @Override
        @NotNull
        public NbtTarget find(@NotNull NbtQuery query) throws CommandSyntaxException {
            this.searches.add(String.valueOf(query.source()));
            ServerNbtReaderTest.this.nowNanos += this.searchNanos;
            if (this.failSearches) throw CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownArgument().createWithContext(new StringReader("test"));
            return new NbtTarget.OfStorage(Identifier.parse((query.storageId() != null) ? query.storageId() : "test:found"));
        }

        @Override
        @NotNull
        public CompoundTag read(@NotNull NbtTarget target) {
            String id = ((NbtTarget.OfStorage) target).id().toString();
            this.reads.add(id);
            try {
                return TagParser.parseCompoundFully(id.equals("test:self") ? OWN_DATA : this.storageData);
            } catch (CommandSyntaxException ex) {
                throw new IllegalStateException(ex);
            }
        }

    }

}
