package de.keksuccino.persephone.event.client;

import com.google.common.net.HostAndPort;
import com.mojang.authlib.GameProfile;
import de.keksuccino.persephone.event.EventType;
import de.keksuccino.persephone.file.type.MediaKind;
import de.keksuccino.persephone.level.LevelSession;
import de.keksuccino.persephone.level.LevelSessions;
import de.keksuccino.persephone.level.ServerAddresses;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.registry.Category;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.world.Difficulty;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;
import java.util.Objects;

/**
 * Events about joining and leaving worlds and servers.
 *
 * <p>If a server sends the player to another one behind the same address, like proxies do, the player leaves the first one and joins the second one, but without {@link #SERVER_JOINING}. Leaving always comes before everything about the next
 * world or server.</p>
 *
 * <p><b>In listeners of {@link #SERVER_LEFT} and {@link #WORLD_LEFT}, the world and the player still exist.</b> The game closes them right after that and then opens its own screen. So to open another screen or to join something else, wait
 * until the game is done:</p>
 * <pre>{@code
 * SessionEvents.SERVER_LEFT.listen(session -> ClientExecutor.TICK_START.execute(() -> this.openLobbyScreen()));
 * }</pre>
 */
public final class SessionEvents {

    private static final Parameter SERVER_IP = SharedVariables.builder("server_ip", ParameterType.SERVER_ADDRESS).example("mc.example.com").optional().build();
    private static final Parameter SERVER_NAME = SharedVariables.builder("server_name", ParameterType.TEXT).example("My Server").optional().build();
    private static final Parameter WORLD_NAME = SharedVariables.builder("world_name", ParameterType.TEXT).example("My World").build();
    private static final Parameter WORLD_SAVE_PATH = SharedVariables.builder("world_save_path", ParameterType.FILE).example("/home/steve/.minecraft/saves/My World").build();
    private static final Parameter WORLD_DIFFICULTY = SharedVariables.builder("world_difficulty", ParameterType.CHOICE).options(Arrays.stream(Difficulty.values()).map(Difficulty::getSerializedName).toArray(String[]::new)).build();
    private static final Parameter WORLD_CHEATS_ALLOWED = SharedVariables.builder("world_cheats_allowed", ParameterType.BOOLEAN).build();
    private static final Parameter WORLD_ICON_PATH = SharedVariables.builder("world_icon_path", ParameterType.FILE).mediaKind(MediaKind.IMAGE).example("/home/steve/.minecraft/saves/My World/icon.png").build();

    /**
     * The game starts to connect to a server or Realm, no matter why, so also through quick play, or because another server transferred the player. Also happens if that fails or gets cancelled later.
     *
     * <p>The screen that shows the progress is already open. If a listener opens another one, the game still connects, but the player doesn't get told anymore if the server rejects them.</p>
     */
    public static final EventType<ServerJoin> SERVER_JOINING = ClientEvents.<ServerJoin>builder("server_joining", Category.SERVER, Availability.EVERYWHERE)
            .variable(SERVER_IP, ServerJoin::address)
            .variable(SERVER_NAME, ServerJoin::name)
            .legacyIdentifiers("start_joining_server")
            .build();

    /**
     * The player joined a server or Realm, or the LAN world of someone else. The world and the player exist, but the loading screen can still be open. Never happens if joining fails.
     */
    public static final EventType<LevelSession> SERVER_JOINED = serverBuilder("server_joined")
            .source(event -> LevelSessions.JOINED.register(session -> fireForServer(event, session))::remove)
            .build();

    /**
     * The player leaves a server that they {@linkplain #SERVER_JOINED joined}, for any reason, also if they get kicked, lose the connection, join something else or close the game. Always has the same data as joining it.
     */
    public static final EventType<LevelSession> SERVER_LEFT = serverBuilder("server_left")
            .source(event -> LevelSessions.LEAVING.register(session -> fireForServer(event, session))::remove)
            .build();

    /**
     * The player joined a local world, and its loading screen closed, so they see the world now. Opening the world to LAN changes nothing.
     */
    public static final EventType<LocalWorld> WORLD_ENTERED = worldBuilder("world_entered")
            .variable("world_is_first_join", ParameterType.BOOLEAN, world -> Boolean.toString(world.session().newWorld()))
            .source(event -> LevelSessions.ENTERED.register(session -> fireForWorld(event, session))::remove)
            .build();

    /**
     * The player leaves a local world that they {@linkplain #WORLD_ENTERED entered}, for any reason, also if they join something else or close the game. The world isn't saved yet.
     */
    public static final EventType<LocalWorld> WORLD_LEFT = worldBuilder("world_left")
            .source(event -> LevelSessions.LEAVING.register(session -> {
                // The game can also close while the world still loads
                if (LevelSessions.hasEntered()) fireForWorld(event, session);
            })::remove)
            .build();

    /**
     * Another player joined the server, or the local world that is open to LAN. Everyone who came before the player saw the world already was there, so they don't count.
     *
     * <p>The game only knows the players in the player list, so the server decides who that is. If it takes someone off the list to hide them, they count as gone, for example.</p>
     */
    public static final EventType<GameProfile> OTHER_PLAYER_JOINED = otherPlayerBuilder("other_player_joined").legacyIdentifiers("other_player_joined_world").build();

    /**
     * Another player left, no matter if they were there before the player or {@linkplain #OTHER_PLAYER_JOINED joined} later. Happens a few ticks after the server told about it, because servers also remove players for a moment to change their
     * skin. Doesn't happen for everyone else when the player leaves.
     */
    public static final EventType<GameProfile> OTHER_PLAYER_LEFT = otherPlayerBuilder("other_player_left").legacyIdentifiers("other_player_left_world").build();

    private SessionEvents() {
    }

    static void registerAll() {
        ClientEvents.register(SERVER_JOINING, SERVER_JOINED, SERVER_LEFT, WORLD_ENTERED, WORLD_LEFT, OTHER_PLAYER_JOINED, OTHER_PLAYER_LEFT);
    }

    @NotNull
    private static EventType.Builder<LevelSession> serverBuilder(@NotNull String id) {
        return ClientEvents.<LevelSession>builder(id, Category.SERVER, Availability.WORLD_MULTIPLAYER)
                .variable(SERVER_IP, LevelSession::address)
                .variable(SERVER_NAME, LevelSession::name);
    }

    @NotNull
    private static EventType.Builder<LocalWorld> worldBuilder(@NotNull String id) {
        return ClientEvents.<LocalWorld>builder(id, Category.WORLD, Availability.WORLD_SINGLEPLAYER)
                .variable(WORLD_NAME, world -> world.session().name())
                .variable(WORLD_SAVE_PATH, LocalWorld::getSavePath)
                .variable(WORLD_DIFFICULTY, world -> world.difficulty().getSerializedName())
                .variable(WORLD_CHEATS_ALLOWED, world -> Boolean.toString(world.cheatsAllowed()))
                .variable(WORLD_ICON_PATH, LocalWorld::getIconPath);
    }

    @NotNull
    private static EventType.Builder<GameProfile> otherPlayerBuilder(@NotNull String id) {
        return ClientEvents.<GameProfile>builder(id, Category.SERVER, Availability.WORLD)
                .variable(SharedVariables.PLAYER_NAME, GameProfile::name)
                .variable(SharedVariables.PLAYER_UUID, player -> player.id().toString());
    }

    /**
     * Gets called by the game, never call this yourself.
     *
     * @param server After a transfer, this still is the first server.
     * @param address Where the game really connects to.
     */
    @ApiStatus.Internal
    public static void onJoiningServer(@NotNull ServerData server, @NotNull ServerAddress address, boolean transfer) {
        LevelSessions.onServerJoining(transfer ? write(address) : null);
        SERVER_JOINING.fireLazily(() -> ServerJoin.of(server, address, transfer));
    }

    private static void fireForServer(@NotNull EventType<LevelSession> event, @NotNull LevelSession session) {
        if (!session.isLocal()) event.fire(session);
    }

    private static void fireForWorld(@NotNull EventType<LocalWorld> event, @NotNull LevelSession session) {
        if (session.isLocal()) event.fireLazily(() -> LocalWorld.ofCurrent(session));
    }

    /**
     * Writes an address like people would enter it, so without the port if it's the default one.
     */
    @NotNull
    private static String write(@NotNull ServerAddress address) {
        String host = address.getHost();
        return ((address.getPort() == ServerAddresses.DEFAULT_PORT) ? HostAndPort.fromHost(host) : HostAndPort.fromParts(host, address.getPort())).toString();
    }

    /**
     * A server that the game starts to connect to.
     *
     * @param name The name in the server list, or the name of the Realm. After a transfer, it's the one of the server that the player joined first. If there is no name, it's the address.
     * @param address Like the player entered it, or where the other server transferred the player to. For Realms, it's the host without the port.
     */
    public record ServerJoin(@NotNull String name, @NotNull String address) {

        @NotNull
        private static ServerJoin of(@NotNull ServerData server, @NotNull ServerAddress address, boolean transfer) {
            String location = (transfer || (server.ip == null) || server.ip.isBlank()) ? write(address) : server.ip;
            return new ServerJoin(((server.name != null) && !server.name.isBlank()) ? server.name : location, location);
        }

    }

    /**
     * A local world at the moment when the player entered or left it.
     *
     * @param session {@link LevelSession#isLocal()} is always TRUE.
     * @param cheatsAllowed If the world allows commands for its owner. Guests in a world that is open to LAN have their own setting.
     */
    public record LocalWorld(@NotNull LevelSession session, @NotNull Difficulty difficulty, boolean cheatsAllowed) {

        @NotNull
        private static LocalWorld ofCurrent(@NotNull LevelSession session) {
            Minecraft minecraft = Minecraft.getInstance();
            return new LocalWorld(session, Objects.requireNonNull(minecraft.level).getDifficulty(), Objects.requireNonNull(minecraft.getSingleplayerServer()).getWorldData().isAllowCommands());
        }

        @NotNull
        private String getSavePath() {
            return Objects.toString(this.session.directory(), "");
        }

        @NotNull
        private String getIconPath() {
            return Objects.toString(this.session.iconFile(), "");
        }

    }

}
