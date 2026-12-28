package de.keksuccino.persephone.placeholder.placeholders.remote;

import de.keksuccino.persephone.networking.PacketCodec;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.gamerules.GameRules;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ServerGameruleReaderTest {

    @BeforeAll
    static void setUpMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @ParameterizedTest
    @ValueSource(strings = {"keep_inventory", "minecraft:keep_inventory", "keepInventory", "advance_time", "disableRaids", "doFireTick"})
    void onlyOperatorsCanReadAllGameRules(String name) {
        assertEquals("", read(name, false));
        assertEquals("false", read("keep_inventory", true));
        assertEquals("false", read("disableRaids", true));
    }

    @ParameterizedTest
    @ValueSource(strings = {"immediate_respawn", "limited_crafting", "reduced_debug_info", "doImmediateRespawn", "doLimitedCrafting", " reducedDebugInfo "})
    void everyoneCanReadTheGameRulesThatClientsAlreadyKnow(String name) {
        assertEquals("false", read(name, false));
    }

    @Test
    void accessRulesOnlyOpenWhatTheyAllow() {
        GameRules gameRules = new GameRules(FeatureFlags.DEFAULT_FLAGS);

        assertEquals("false", ServerGameruleReader.read(gameRules, "keepInventory", false, rule -> rule == GameRules.KEEP_INVENTORY).text());
        assertEquals("", ServerGameruleReader.read(gameRules, "pvp", false, rule -> rule == GameRules.KEEP_INVENTORY).text());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"name\":null}", "{\"name\":\"\"}", "{\"name\":\"keep_inventory\",\"permitted\":true}", "{\"name\":\"../../secret\"}", "{\"name\":\":::\"}"})
    void manipulatedPacketsGetNothing(String packet) throws Exception {
        assertEquals("", read(PacketCodec.json(GameruleQuery.class).decode(packet).name(), false));
    }

    @Test
    void tooLongNamesGetRejected() {
        String name = " ".repeat(ServerGameruleReader.MAX_NAME_LENGTH) + "keep_inventory";

        assertEquals("", read(name, true));
    }

    private static String read(@Nullable String name, boolean permitted) {
        return ServerGameruleReader.read(new GameRules(FeatureFlags.DEFAULT_FLAGS), name, permitted, rule -> false).text();
    }

}
