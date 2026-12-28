package de.keksuccino.persephone.networking;

import de.keksuccino.persephone.networking.wire.PayloadFormat;
import de.keksuccino.persephone.networking.wire.WireLimits;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.charset.CharacterCodingException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;

/**
 * Sends packets between the client and the server of a mod. Works in singleplayer too, and players and servers without the mod never notice anything of it.
 *
 * <pre>{@code
 * public final class MyPackets {
 *
 *     public static final PacketChannel CHANNEL = PacketChannel.builder("mymod").build();
 *
 *     // Gets called in onInitialize() on Fabric and in the constructor of the @Mod class on NeoForge, on clients AND dedicated servers
 *     public static void registerAll() {
 *         CHANNEL.clientbound("show_title", ShowTitlePacket.class).register((packet, connection) -> MyTitles.show(packet.title()));
 *         CHANNEL.serverbound("set_nickname", SetNicknamePacket.class).register((packet, player) -> Nicknames.set(player, packet.nickname()));
 *     }
 *
 * }
 *
 * public record ShowTitlePacket(String title) {
 * }
 *
 * MyPackets.CHANNEL.sendToPlayer(player, new ShowTitlePacket("Hello!"));
 * MyPackets.CHANNEL.sendToServer(new SetNicknamePacket("Steve"));
 * }</pre>
 *
 * <ul>
 *     <li>Channels and packets have to get registered while the game loads. Later, {@link Builder#build()} and all register methods throw an exception.</li>
 *     <li>Both sides tell each other that they have the mod right after the player joined. Before that, and if the other side doesn't have it, packets don't get sent. To send something as soon as
 *     possible, use {@link Builder#onPlayerReady(BiConsumer)} and {@link Builder#onServerReady(BiConsumer)}.</li>
 *     <li>Packets can be up to 8 MiB large as JSON. Large ones get split automatically. They arrive in the order they got sent in.</li>
 *     <li>Players can send 128 MiB at once, which refill with 16 MiB per second. The server ignores packets that are too much.</li>
 *     <li>For questions with an answer, see {@link #request(String, Class, Class)}.</li>
 * </ul>
 */
public final class PacketChannel {

    static final char NAME_SEPARATOR = ':';

    private final PacketNetwork network;
    private final String modId;
    private final PayloadFormat payloadFormat;
    private final String handshakeName;
    private final List<CustomPacketPayload> handshakeToServer;
    private final List<CustomPacketPayload> handshakeToClient;
    private final int maxBytesFromClients;
    private final MessageRegistry<Connection> clientbound = new MessageRegistry<>("clientbound");
    private final MessageRegistry<ServerPlayer> serverbound = new MessageRegistry<>("serverbound");
    private final MessageReceiver<Connection> clientReceiver;
    private final MessageReceiver<ServerPlayer> serverReceiver;

    private PacketChannel(@NotNull PacketNetwork network, @NotNull Builder options) {
        this.network = network;
        this.modId = options.modId;
        this.payloadFormat = new PayloadFormat(options.messagePayloadId, options.chunkPayloadId, options.neoForgeVersion);
        this.handshakeName = options.handshakeName;
        String handshake = this.handshakeName + NAME_SEPARATOR + Handshake.encode(options.protocolVersion, options.features);
        this.handshakeToServer = this.splitHandshake(WireLimits.TO_SERVER, handshake);
        this.handshakeToClient = this.splitHandshake(WireLimits.TO_CLIENT, handshake);
        this.maxBytesFromClients = options.maxBytesFromClients;
        this.clientReceiver = new MessageReceiver<>(this.modId, this.handshakeName, this.clientbound, options.serverReadyListeners);
        this.serverReceiver = new MessageReceiver<>(this.modId, this.handshakeName, this.serverbound, options.playerReadyListeners);
    }

    @NotNull
    private List<CustomPacketPayload> splitHandshake(@NotNull String direction, @NotNull String handshake) {
        try {
            // Can't get split into chunks, because the other side only accepts them after the handshake
            List<CustomPacketPayload> payloads = this.payloadFormat.split(direction, handshake, WireLimits.MAX_SINGLE_MESSAGE_BYTES);
            if (payloads != null) return payloads;
        } catch (CharacterCodingException ignore) {
            // Handled below
        }
        throw new IllegalArgumentException("The features of the packet channel of the mod '" + this.modId + "' can't get sent");
    }

    /**
     * @param modId The ID of your mod. One channel per mod is enough.
     */
    @NotNull
    public static Builder builder(@NotNull String modId) {
        return new Builder(modId);
    }

    /**
     * Starts to register a packet that the server sends to clients. Only does something after calling {@link PacketBuilder#register(Object)}.
     *
     * @param name Has to be unique for this direction and the same on both sides. Can't contain colons.
     * @param packetClass A normal class or record that can get converted to JSON.
     */
    @NotNull
    public <T> PacketBuilder<T, ClientPacketHandler<T>> clientbound(@NotNull String name, @NotNull Class<T> packetClass) {
        return new PacketBuilder<>(name, packetClass, (packet, handler) -> {
            PacketCodec<T> codec = packet.codec();
            this.checkRegistration(name);
            this.clientbound.registerPacket(packet, (data, connection, session) -> handler.handle(codec.decode(data), connection));
        });
    }

    /**
     * Starts to register a packet that clients send to the server. Only does something after calling {@link PacketBuilder#register(Object)}.
     *
     * @param name Has to be unique for this direction and the same on both sides. Can't contain colons.
     * @param packetClass A normal class or record that can get converted to JSON.
     */
    @NotNull
    public <T> PacketBuilder<T, ServerPacketHandler<T>> serverbound(@NotNull String name, @NotNull Class<T> packetClass) {
        return new PacketBuilder<>(name, packetClass, (packet, handler) -> {
            PacketCodec<T> codec = packet.codec();
            this.checkRegistration(name);
            this.serverbound.registerPacket(packet, (data, player, session) -> handler.handle(codec.decode(data), player));
        });
    }

    /**
     * Starts to register a question that clients ask the server. Only does something after calling {@link RequestBuilder#register(RequestHandler)}.
     *
     * <pre>{@code
     * public static final RequestType<BalanceRequest, BalanceAnswer> BALANCE = CHANNEL.request("balance", BalanceRequest.class, BalanceAnswer.class).register((request, player) -> new BalanceAnswer(Bank.getBalance(player)));
     *
     * BALANCE.send(new BalanceRequest()).thenAccept(answer -> showBalance(answer.balance()));
     * }</pre>
     *
     * @param name Has to be unique for both directions and the same on both sides. Can't contain colons.
     */
    @NotNull
    public <Q, A> RequestBuilder<Q, A> request(@NotNull String name, @NotNull Class<Q> requestClass, @NotNull Class<A> answerClass) {
        return new RequestBuilder<>(this, name, requestClass, answerClass);
    }

    void checkRegistration(@NotNull String name) {
        this.network.checkNotFrozen("the packet '" + name + "' of the mod '" + this.modId + "'");
        if (name.equals(this.handshakeName)) throw new IllegalArgumentException("The name '" + name + "' is already used for the handshake");
    }

    /**
     * Can get called in every thread. Does nothing on dedicated servers.
     *
     * @throws IllegalArgumentException If the packet didn't get registered with {@link #serverbound(String, Class)}.
     */
    @NotNull
    public PacketSendResult sendToServer(@NotNull Object packet) {
        return this.send(this.serverbound, packet, WireLimits.TO_SERVER, this.network.getServerSession(this));
    }

    /**
     * @throws IllegalArgumentException If the packet didn't get registered with {@link #clientbound(String, Class)}.
     */
    @NotNull
    public PacketSendResult sendToPlayer(@NotNull ServerPlayer player, @NotNull Object packet) {
        return this.send(this.clientbound, packet, WireLimits.TO_CLIENT, this.network.getPlayerSession(this, player));
    }

    @NotNull
    PacketSendResult send(@NotNull MessageRegistry<?> registry, @NotNull Object packet, @NotNull String direction, @Nullable ChannelSession session) {
        MessageRegistry.Outgoing<Object> type = registry.getOutgoing(packet);
        if (session == null) return PacketSendResult.NOT_CONNECTED;
        if (!session.isReady()) return PacketSendResult.NOT_INSTALLED;
        return this.encode(type, packet, direction).sendTo(session);
    }

    /**
     * Skips players that don't have the mod. Faster than calling {@link #sendToPlayer(ServerPlayer, Object)} for each player, because the packet only gets converted once.
     *
     * @return How many players got the packet.
     * @throws IllegalArgumentException If the packet didn't get registered with {@link #clientbound(String, Class)}.
     */
    public int sendToPlayers(@NotNull Iterable<ServerPlayer> players, @NotNull Object packet) {
        MessageRegistry.Outgoing<Object> type = this.clientbound.getOutgoing(packet);
        OutgoingPacket outgoing = null;
        int sent = 0;
        for (ServerPlayer player : players) {
            ChannelSession session = this.network.getPlayerSession(this, player);
            if ((session == null) || !session.isReady()) continue;
            if (outgoing == null) outgoing = this.encode(type, packet, WireLimits.TO_CLIENT);
            if (outgoing.sendTo(session).isSent()) sent++;
        }
        return sent;
    }

    /**
     * Sends the packet to all players on the server that have the mod.
     *
     * @see #sendToPlayers(Iterable, Object)
     */
    public int sendToAll(@NotNull MinecraftServer server, @NotNull Object packet) {
        return this.sendToPlayers(server.getPlayerList().getPlayers(), packet);
    }

    @NotNull
    private <T> OutgoingPacket encode(@NotNull MessageRegistry.Outgoing<T> type, @NotNull T packet, @NotNull String direction) {
        return OutgoingPacket.encode(this, direction, type.name(), "", type.codec(), packet);
    }

    /**
     * @return If the client is on a server that has the mod. Gets true shortly after joining.
     */
    public boolean isServerReady() {
        return this.getServerInfo() != null;
    }

    /**
     * @return If the player has the mod. Gets true shortly after joining.
     */
    public boolean isPlayerReady(@NotNull ServerPlayer player) {
        return this.getPlayerInfo(player) != null;
    }

    /**
     * @return What the server told about its version of this channel, or NULL if {@link #isServerReady()} is false.
     */
    @Nullable
    public PacketPeer getServerInfo() {
        ChannelSession session = this.network.getServerSession(this);
        return (session != null) ? session.getPeer() : null;
    }

    /**
     * @return What the client of the player told about its version of this channel, or NULL if {@link #isPlayerReady(ServerPlayer)} is false.
     */
    @Nullable
    public PacketPeer getPlayerInfo(@NotNull ServerPlayer player) {
        ChannelSession session = this.network.getPlayerSession(this, player);
        return (session != null) ? session.getPeer() : null;
    }

    @NotNull
    public String getModId() {
        return this.modId;
    }

    /**
     * Only for the loader modules.
     */
    @ApiStatus.Internal
    @NotNull
    public PayloadFormat getPayloadFormat() {
        return this.payloadFormat;
    }

    @NotNull
    PacketNetwork getNetwork() {
        return this.network;
    }

    @NotNull
    List<CustomPacketPayload> getHandshakeToServer() {
        return this.handshakeToServer;
    }

    @NotNull
    List<CustomPacketPayload> getHandshakeToClient() {
        return this.handshakeToClient;
    }

    int getMaxBytesFromClients() {
        return this.maxBytesFromClients;
    }

    @NotNull
    MessageRegistry<Connection> getClientbound() {
        return this.clientbound;
    }

    @NotNull
    MessageRegistry<ServerPlayer> getServerbound() {
        return this.serverbound;
    }

    @NotNull
    MessageReceiver<Connection> getClientReceiver() {
        return this.clientReceiver;
    }

    @NotNull
    MessageReceiver<ServerPlayer> getServerReceiver() {
        return this.serverReceiver;
    }

    public static final class Builder {

        private final String modId;
        private final Set<String> features = new LinkedHashSet<>();
        private final List<BiConsumer<ServerPlayer, PacketPeer>> playerReadyListeners = new ArrayList<>();
        private final List<BiConsumer<Connection, PacketPeer>> serverReadyListeners = new ArrayList<>();
        private Identifier messagePayloadId;
        private Identifier chunkPayloadId;
        private String neoForgeVersion = "1";
        private String handshakeName = "handshake";
        private int protocolVersion;
        private int maxBytesFromClients = WireLimits.MAX_MESSAGE_BYTES;

        private Builder(@NotNull String modId) {
            this.modId = Objects.requireNonNull(modId);
            this.messagePayloadId = Identifier.fromNamespaceAndPath(modId, "packet");
            this.chunkPayloadId = Identifier.fromNamespaceAndPath(modId, "packet_chunk");
        }

        /**
         * A number that the other side can read with {@link PacketPeer#protocolVersion()}, for example to not send packets that old versions of the mod don't know. Different versions can always
         * connect to each other. 0 by default, which doesn't get sent.
         */
        @NotNull
        public Builder protocolVersion(int protocolVersion) {
            if (protocolVersion < 0) throw new IllegalArgumentException("The protocol version can't be negative: " + protocolVersion);
            this.protocolVersion = protocolVersion;
            return this;
        }

        /**
         * Tells the other side that this side supports something, see {@link PacketPeer#hasFeature(String)}. Useful for things that depend on the settings of the mod and not on its version.
         */
        @NotNull
        public Builder feature(@NotNull String feature) {
            if (feature.isEmpty() || (feature.length() > Handshake.MAX_FEATURE_LENGTH)) throw new IllegalArgumentException("Features need between 1 and " + Handshake.MAX_FEATURE_LENGTH + " characters: '" + feature + "'");
            if ((this.features.size() >= Handshake.MAX_FEATURES) && !this.features.contains(feature)) throw new IllegalArgumentException("Channels can't have more than " + Handshake.MAX_FEATURES + " features");
            this.features.add(feature);
            return this;
        }

        /**
         * Runs in the main thread of the server as soon as it knows that a player has the mod, one time after every join. From then on, the player can get packets.
         */
        @NotNull
        public Builder onPlayerReady(@NotNull BiConsumer<ServerPlayer, PacketPeer> listener) {
            this.playerReadyListeners.add(Objects.requireNonNull(listener));
            return this;
        }

        /**
         * Runs in the main thread of the client as soon as it knows that the server has the mod, one time after every join. From then on, the server can get packets.
         */
        @NotNull
        public Builder onServerReady(@NotNull BiConsumer<Connection, PacketPeer> listener) {
            this.serverReadyListeners.add(Objects.requireNonNull(listener));
            return this;
        }

        /**
         * Clients can't send packets to the server that are larger than this. 8 MiB by default, which is also the maximum. Can't be less than 30 KiB. A low limit makes it harder for modified clients to
         * slow down the server, so set one if clients only send small packets.
         */
        @NotNull
        public Builder maxBytesFromClients(int maxBytes) {
            if ((maxBytes < WireLimits.MAX_SINGLE_MESSAGE_BYTES) || (maxBytes > WireLimits.MAX_MESSAGE_BYTES)) throw new IllegalArgumentException("The limit has to be between " + WireLimits.MAX_SINGLE_MESSAGE_BYTES + " and " + WireLimits.MAX_MESSAGE_BYTES + " bytes: " + maxBytes);
            this.maxBytesFromClients = maxBytes;
            return this;
        }

        /**
         * The IDs the packets have in the network protocol of Minecraft. Only needed to stay compatible to a mod version that already used other ones than {@code modid:packet} and
         * {@code modid:packet_chunk}.
         *
         * @param messageId For everything up to 30 KiB.
         * @param chunkId For the parts of larger packets.
         */
        @NotNull
        public Builder payloadIds(@NotNull Identifier messageId, @NotNull Identifier chunkId) {
            if (messageId.equals(chunkId)) throw new IllegalArgumentException("Both payloads need their own ID: " + messageId);
            this.messagePayloadId = messageId;
            this.chunkPayloadId = chunkId;
            return this;
        }

        /**
         * The name of the packet that tells the other side that the mod is there, {@code handshake} by default. Only needed to stay compatible to a mod version that already used another one.
         */
        @NotNull
        public Builder handshakeName(@NotNull String name) {
            if (name.isEmpty() || (name.indexOf(NAME_SEPARATOR) >= 0)) throw new IllegalArgumentException("Packet names can't be empty or contain colons: '" + name + "'");
            this.handshakeName = name;
            return this;
        }

        /**
         * The version NeoForge knows the payloads by, {@code 1} by default. Only needed to stay compatible to a mod version that already used another one.
         *
         * <p><b>Never change this for a new version of your mod.</b> If both sides have the mod with different values here, NeoForge refuses to connect them. Use {@link #protocolVersion(int)} instead.</p>
         */
        @NotNull
        public Builder neoForgeVersion(@NotNull String version) {
            if (version.isBlank()) throw new IllegalArgumentException("NeoForge needs a version that isn't blank");
            this.neoForgeVersion = version;
            return this;
        }

        /**
         * @throws IllegalStateException If the game already finished loading.
         */
        @NotNull
        public PacketChannel build() {
            return this.build(PacketNetwork.INSTANCE);
        }

        @NotNull
        PacketChannel build(@NotNull PacketNetwork network) {
            PacketChannel channel = new PacketChannel(network, this);
            network.addChannel(channel);
            return channel;
        }

    }

}
