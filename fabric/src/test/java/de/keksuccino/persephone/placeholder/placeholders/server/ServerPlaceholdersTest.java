package de.keksuccino.persephone.placeholder.placeholders.server;

import de.keksuccino.persephone.level.ServerInfo;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.Placeholder;
import de.keksuccino.persephone.placeholder.PlaceholderParser;
import de.keksuccino.persephone.placeholder.PlaceholderRegistry;
import de.keksuccino.persephone.placeholder.TestPlaceholders;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerPlaceholdersTest {

    private static final ServerInfo ONLINE = new ServerInfo(ServerInfo.State.ONLINE, Component.literal("Welcome"), Component.literal("1.8 - 26.4"), 47, Component.literal("5/20"), 5, 20, List.of(), 35L, null);
    private static final ServerInfo WITHOUT_PING = new ServerInfo(ServerInfo.State.ONLINE, Component.literal("Welcome"), Component.literal("26.4"), 47, Component.literal("5/20"), 5, 20, List.of(), -1L, null);
    private static final ServerInfo PINGING = new ServerInfo(ServerInfo.State.PINGING, Component.literal("Pinging"), null, 0, null, -1, -1, List.of(), -1L, null);
    private static final ServerInfo OFFLINE = new ServerInfo(ServerInfo.State.OFFLINE, Component.literal("Offline"), null, 0, null, -1, -1, List.of(), -1L, null);

    @BeforeAll
    static void registerPlaceholders() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        ServerPlaceholders.registerAll();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "serverping | {ip=someserver.com:25565}",
            "serverstatus | {ip=someserver.com:25565}",
            "serverversion | {ip=someserver.com:25565}",
            "serverplayercount | {ip=someserver.com:25565}",
            "servermotd | {ip=someserver.com:25565, line=1}"
    })
    void placeholdersKeepTheirValuesAndStayInTheTextWithoutAnAddress(String id, String exampleValues) {
        Placeholder placeholder = PlaceholderRegistry.getPlaceholder(id);

        assertEquals(exampleValues, placeholder.getDefaultPlaceholderString().values.toString());
        assertTrue(placeholder.canRunAsync());
        assertNull(placeholder.getReplacementFor(DeserializedPlaceholderString.of(id, "line", "1")));
    }

    @Test
    void motdsNeedAValidLine() {
        ServerMotdPlaceholder placeholder = new ServerMotdPlaceholder();

        assertNull(placeholder.getReplacementFor(DeserializedPlaceholderString.of("servermotd", "ip", "localhost")));
        assertNull(placeholder.getReplacementFor(DeserializedPlaceholderString.of("servermotd", "ip", "localhost", "line", "first")));
    }

    @Test
    void serversCountAsOnlineIfTheySendTheirInfo() {
        assertEquals("§aOnline", ServerPlaceholders.getStatus(ONLINE));
        assertEquals("§aOnline", ServerPlaceholders.getStatus(WITHOUT_PING));
        assertEquals("§cOffline", ServerPlaceholders.getStatus(PINGING));
        assertEquals("§cOffline", ServerPlaceholders.getStatus(OFFLINE));
    }

    @Test
    void offlineServersHaveFixedValues() {
        assertEquals("1.8 - 26.4", ServerPlaceholders.getVersion(ONLINE));
        assertEquals("5/20", ServerPlaceholders.getPlayerCount(ONLINE));
        assertEquals("", ServerPlaceholders.getVersion(PINGING));
        assertEquals("", ServerPlaceholders.getVersion(OFFLINE));
        assertEquals("0/0", ServerPlaceholders.getPlayerCount(OFFLINE));
    }

    /**
     * There is no game that could ping the server, so it never answers.
     */
    @Test
    void unknownVersionsShowNothing() {
        TestPlaceholders.setMainThread(Thread.currentThread());
        try {
            assertEquals("Version: !", PlaceholderParser.replacePlaceholders("Version: " + DeserializedPlaceholderString.of("serverversion", "ip", "localhost") + "!"));
        } finally {
            TestPlaceholders.setMainThread(null);
        }
    }

    @Test
    void motdsHaveTwoLines() {
        assertEquals("first", ServerMotdPlaceholder.getLine("first\nsecond\nthird", 1));
        assertEquals("second", ServerMotdPlaceholder.getLine("first\nsecond\nthird", 2));
        assertEquals("first", ServerMotdPlaceholder.getLine("first\nsecond", -5));
        assertEquals("second", ServerMotdPlaceholder.getLine("first\nsecond", 99));
        assertEquals("only", ServerMotdPlaceholder.getLine("only", 1));
        assertEquals("", ServerMotdPlaceholder.getLine("only", 2));
        // An empty second line must not make the first one disappear
        assertEquals("Welcome", ServerMotdPlaceholder.getLine("Welcome\n", 1));
        assertEquals("", ServerMotdPlaceholder.getLine("Welcome\n", 2));
        assertEquals("", ServerMotdPlaceholder.getLine("", 1));
    }

}
