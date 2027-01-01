package de.keksuccino.persephone.event.client;

import com.mojang.authlib.GameProfile;
import de.keksuccino.persephone.event.EventTrigger;
import de.keksuccino.persephone.event.EventType;
import de.keksuccino.persephone.level.LevelSession;
import de.keksuccino.persephone.level.LevelSessions;
import de.keksuccino.persephone.lifecycle.ClientHooks;
import de.keksuccino.persephone.testing.TestInstances;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.QueryProperties;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.storage.WorldData;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Plays whole sessions with the real {@link LevelSessions} and a game that only has the things it asks for.
 */
class SessionEventsTest {

    private static final Path WORLD = Path.of("saves", "My World").toAbsolutePath();
    private static final String[] WORLD_VARIABLES = {"world_name", "world_save_path", "world_difficulty", "world_cheats_allowed", "world_icon_path"};
    private static final String WORLD_PATHS = "My World|" + WORLD + "|%s|%s|" + WORLD.resolve("icon.png");

    private static Object previousMinecraft;
    private static Minecraft minecraft;

    private final List<String> happened = new ArrayList<>();
    private final List<EventType.Listener> listeners = new ArrayList<>();
    private ClientLevel.ClientLevelData levelData;
    private boolean cheats = true;

    @BeforeAll
    static void createGame() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        previousMinecraft = TestInstances.getField(Minecraft.class, "instance", null);
        minecraft = TestInstances.allocate(Minecraft.class);
        TestInstances.setField(Minecraft.class, "gui", minecraft, TestInstances.allocate(Gui.class));
        TestInstances.setField(Minecraft.class, "instance", null, minecraft);
    }

    @AfterAll
    static void removeGame() {
        TestInstances.setField(Minecraft.class, "instance", null, previousMinecraft);
    }

    @BeforeEach
    void startGame() {
        this.record(SessionEvents.SERVER_JOINING, "server_ip", "server_name");
        this.record(SessionEvents.SERVER_JOINED, "server_ip", "server_name");
        this.record(SessionEvents.SERVER_LEFT, "server_ip", "server_name");
        this.tick();
    }

    @AfterEach
    void removeListeners() {
        this.leave();
        this.listeners.forEach(EventType.Listener::remove);
        // Stops the tracking, so the next test starts from the beginning
        this.tick();
    }

    @Test
    void worldsHaveTheDataFromTheMomentWhenThePlayerEntersAndLeaves() {
        this.recordWorlds();
        this.loadWorld();
        this.tick();
        this.expect();

        this.setLoading(false);
        this.tick();
        this.tick();
        this.expect("world_entered: " + WORLD_PATHS.formatted("normal", "true") + "|true");

        this.levelData.setDifficulty(Difficulty.PEACEFUL);
        this.cheats = false;
        this.leave();
        this.tick();
        this.expect("world_left: " + WORLD_PATHS.formatted("peaceful", "false"));
    }

    @Test
    void otherScreensAboveTheLoadingScreenDontFinishLoading() {
        this.recordWorlds();
        this.loadWorld();
        this.tick();
        TestInstances.setField(Gui.class, "screen", minecraft.gui, null);
        this.tick();
        this.expect();

        this.setLoading(false);
        this.tick();
        this.expect("world_entered: " + WORLD_PATHS.formatted("normal", "true") + "|true");
    }

    @Test
    void worldsThatNeverFinishedLoadingCantBeLeft() {
        this.recordWorlds();
        this.loadWorld();
        this.tick();
        this.leave();
        this.tick();
        this.expect();
    }

    @Test
    void worldsCanBeLeftWhileAnotherDimensionLoads() {
        this.recordWorlds();
        this.loadWorld();
        this.tick();
        this.setLoading(false);
        this.tick();
        this.happened.clear();

        this.setLoading(true);
        this.tick();
        this.leave();
        this.expect("world_left: " + WORLD_PATHS.formatted("normal", "true"));
    }

    @Test
    void listenersThatGetAddedInTheWorldOnlyHearAboutLeavingIt() {
        // No listener at all, so nothing knows about the world yet
        this.listeners.forEach(EventType.Listener::remove);
        this.tick();
        this.loadWorld();
        this.setLoading(false);
        this.recordWorlds();
        this.tick();
        this.tick();
        this.expect();

        this.leave();
        this.expect("world_left: " + WORLD_PATHS.formatted("normal", "true"));
    }

    @Test
    void proxiesCanSendThePlayerToAnotherServer() {
        this.recordWorlds();
        ServerData server = new ServerData("My Server", "MC.example.com", ServerData.Type.OTHER);
        SessionEvents.onJoiningServer(server, ServerAddress.parseString(server.ip), false);
        this.joinServer(server);
        this.tick();
        this.expect("server_joining: MC.example.com|My Server", "server_joined: MC.example.com|My Server");

        this.leave();
        this.joinServer(server);
        this.tick();
        this.setLoading(false);
        this.tick();
        this.expect("server_left: MC.example.com|My Server", "server_joined: MC.example.com|My Server");

        this.leave();
        this.expect("server_left: MC.example.com|My Server");
    }

    @Test
    void transferredPlayersAreOnTheNewServer() {
        // The game keeps using this one for the new server too
        ServerData server = new ServerData("My Server", "hub.example.com", ServerData.Type.OTHER);
        SessionEvents.onJoiningServer(server, ServerAddress.parseString(server.ip), false);
        this.joinServer(server);
        this.tick();
        this.leave();
        SessionEvents.onJoiningServer(server, new ServerAddress("game.example.com", 25570, QueryProperties.EMPTY), true);
        this.joinServer(server);
        this.tick();
        this.leave();
        SessionEvents.onJoiningServer(server, ServerAddress.parseString(server.ip), false);
        this.joinServer(server);
        this.tick();

        this.expect("server_joining: hub.example.com|My Server", "server_joined: hub.example.com|My Server", "server_left: hub.example.com|My Server",
                "server_joining: game.example.com:25570|My Server", "server_joined: game.example.com:25570|My Server", "server_left: game.example.com:25570|My Server",
                "server_joining: hub.example.com|My Server", "server_joined: hub.example.com|My Server");
    }

    @ParameterizedTest
    @CsvSource({"game.example.com, 25565, game.example.com", "game.example.com, 25570, game.example.com:25570", "::1, 25565, [::1]", "::1, 25570, [::1]:25570"})
    void addressesLookLikePeopleEnterThem(String host, int port, String expected) {
        ServerData server = new ServerData(" ", "hub.example.com", ServerData.Type.OTHER);
        SessionEvents.onJoiningServer(server, new ServerAddress(host, port, QueryProperties.EMPTY), true);
        this.joinServer(server);
        this.tick();
        // Without a name, it's the address
        this.expect("server_joining: " + expected + "|" + expected, "server_joined: " + expected + "|" + expected);
    }

    @Test
    void onlyPlayersInTheWorldOfAServerHaveAnAddress() {
        ServerData server = new ServerData("My Server", "hub.example.com", ServerData.Type.OTHER);
        SessionEvents.onJoiningServer(server, new ServerAddress("game.example.com", 25565, QueryProperties.EMPTY), true);
        this.joinServer(server);
        assertEquals("game.example.com", LevelSessions.getServerAddress());
        this.leave();
        assertNull(LevelSessions.getServerAddress());

        this.loadWorld();
        assertNull(LevelSessions.getServerAddress());
        // While the game saves the world, only the player is still there
        TestInstances.setField(Minecraft.class, "singleplayerServer", minecraft, null);
        minecraft.level = null;
        assertNull(LevelSessions.getServerAddress());
    }

    @Test
    void missingValuesAreEmpty() {
        SessionEvents.SERVER_JOINED.fire(new LevelSession("", null, null, false));
        this.expect("server_joined: |");
    }

    @Test
    void otherPlayersHaveTheirNameAndUuid() {
        UUID id = UUID.randomUUID();
        this.record(SessionEvents.OTHER_PLAYER_JOINED, "player_name", "player_uuid");
        this.record(SessionEvents.OTHER_PLAYER_LEFT, "player_name", "player_uuid");
        SessionEvents.OTHER_PLAYER_JOINED.fire(new GameProfile(id, "Alex"));
        SessionEvents.OTHER_PLAYER_LEFT.fire(new GameProfile(id, "Alex"));
        this.expect("other_player_joined: Alex|" + id, "other_player_left: Alex|" + id);
    }

    private void recordWorlds() {
        this.record(SessionEvents.WORLD_ENTERED, "world_name", "world_save_path", "world_difficulty", "world_cheats_allowed", "world_icon_path", "world_is_first_join");
        this.record(SessionEvents.WORLD_LEFT, WORLD_VARIABLES);
    }

    private void record(EventType<?> event, String... variables) {
        this.listeners.add(EventTrigger.of(event).listen(context -> this.happened.add(event.getIdentifier() + ": " + String.join("|", Arrays.stream(variables).map(name -> context.getVariables().get(name)).toList()))));
    }

    private void expect(String... events) {
        assertEquals(List.of(events), this.happened);
        this.happened.clear();
    }

    private void tick() {
        ClientHooks.TICK_START.run();
    }

    private void loadWorld() {
        LevelSessions.onLocalWorldLoading(WORLD, true);
        IntegratedServer server = TestInstances.allocate(IntegratedServer.class);
        TestInstances.setField(MinecraftServer.class, "worldData", server, Proxy.newProxyInstance(WorldData.class.getClassLoader(), new Class<?>[] {WorldData.class}, (proxy, method, args) -> switch (method.getName()) {
            case "getLevelName" -> "My World";
            case "isAllowCommands" -> this.cheats;
            default -> throw new UnsupportedOperationException(method.getName());
        }));
        TestInstances.setField(Minecraft.class, "singleplayerServer", minecraft, server);
        this.join(null);
    }

    private void joinServer(ServerData server) {
        this.join(server);
    }

    private void join(ServerData server) {
        this.levelData = new ClientLevel.ClientLevelData(Difficulty.NORMAL, false, false);
        ClientLevel level = TestInstances.allocate(ClientLevel.class);
        TestInstances.setField(ClientLevel.class, "clientLevelData", level, this.levelData);
        ClientPacketListener connection = TestInstances.allocate(ClientPacketListener.class);
        TestInstances.setField(ClientCommonPacketListenerImpl.class, "serverData", connection, server);
        LocalPlayer player = TestInstances.allocate(LocalPlayer.class);
        TestInstances.setField(LocalPlayer.class, "connection", player, connection);
        minecraft.level = level;
        minecraft.player = player;
        this.setLoading(true);
    }

    private void setLoading(boolean loading) {
        TestInstances.setField(Gui.class, "screen", minecraft.gui, loading ? TestInstances.allocate(LevelLoadingScreen.class) : null);
        if (minecraft.player != null) TestInstances.setField(ClientPacketListener.class, "clientLoaded", minecraft.player.connection, !loading);
    }

    /**
     * In the same order as the game.
     */
    private void leave() {
        LevelSessions.onLeaving();
        TestInstances.setField(Minecraft.class, "singleplayerServer", minecraft, null);
        minecraft.level = null;
        this.setLoading(false);
        minecraft.player = null;
    }

}
