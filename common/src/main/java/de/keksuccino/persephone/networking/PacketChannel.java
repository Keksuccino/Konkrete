package de.keksuccino.persephone.networking;

import de.keksuccino.persephone.networking.wire.PayloadFormat;
import de.keksuccino.persephone.networking.wire.WireLimits;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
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
 *     <li>Packets arrive in the order they got sent in. They can be up to 8 MiB large as JSON, and large ones get split automatically. Larger ones don't get sent, which returns
 *     {@link PacketSendResult#TOO_LARGE}. {@link Builder#maxBytesFromClients(int)} can lower that limit for clients.</li>
 *     <li>The server protects itself from players that send too much. For each channel, a player can send 16 MiB per second on average, and up to 128 MiB in a short time. The server ignores everything
 *     above that and only writes it into its log, so the client never notices it. Clients have no such limit for packets from the server.</li>
 *     <li>For questions with an answer, see {@link #request(String, Class, Class)}.</li>
 * </ul>
 */
public final class PacketChannel {

    static final char NAME_SEPARATOR = ':';

    private final PacketNetwork network;
    private final String modId;
    private final PayloadFormat payloadFormat;
    private final List<CustomPacketPayload> handshake;
    private final int maxBytesFromClients;
    private final MessageRegistry<Connection> clientbound = new MessageRegistry<>("clientbound");
    private final MessageRegistry<ServerPlayer> serverbound = new MessageRegistry<>("serverbound");
    private final MessageReceiver<Connection> clientReceiver;
    private final MessageReceiver<ServerPlayer> serverReceiver;

    private PacketChannel(@NotNull PacketNetwork network, @NotNull Builder options) {
        this.network = network;
        this.modId = options.modId;
        this.payloadFormat = new PayloadFormat(options.modId);
        this.handshake = this.splitHandshake(Handshake.NAME + NAME_SEPARATOR + Handshake.encode(options.protocolVersion, options.features));
        this.maxBytesFromClients = options.maxBytesFromClients;
        this.clientReceiver = new MessageReceiver<>(this.modId, this.clientbound, options.serverReadyListeners);
        this.serverReceiver = new MessageReceiver<>(this.modId, this.serverbound, options.playerReadyListeners);
    }

    @NotNull
    private List<CustomPacketPayload> splitHandshake(@NotNull String handshake) {
        try {
            // Can't get split into chunks, because the other side only accepts them after the handshake
            List<CustomPacketPayload> payloads = this.payloadFormat.split(handshake, WireLimits.MAX_SINGLE_MESSAGE_BYTES);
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
     * @param packetClass The class of the packet, which also has to be unique for this direction. Best is a record with simple values like numbers, texts, lists and other records, because it gets
     *                    converted to JSON with the normal rules of Gson. These rules don't know the types of Minecraft, like {@link net.minecraft.network.chat.Component}. Send those as text, or use
     *                    {@link PacketBuilder#gson(com.google.gson.Gson)} or {@link PacketBuilder#codec(PacketCodec)}.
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
     * @param packetClass The class of the packet, which also has to be unique for this direction. Best is a record with simple values like numbers, texts, lists and other records, because it gets
     *                    converted to JSON with the normal rules of Gson. These rules don't know the types of Minecraft, like {@link net.minecraft.network.chat.Component}. Send those as text, or use
     *                    {@link PacketBuilder#gson(com.google.gson.Gson)} or {@link PacketBuilder#codec(PacketCodec)}.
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
     * <p>Both classes get converted to JSON with the normal rules of Gson, which don't know the types of Minecraft. {@link RequestBuilder#codecs(PacketCodec, PacketCodec)} can change that.</p>
     *
     * @param name Has to be unique for both directions and the same on both sides. Can't contain colons.
     */
    @NotNull
    public <Q, A> RequestBuilder<Q, A> request(@NotNull String name, @NotNull Class<Q> requestClass, @NotNull Class<A> answerClass) {
        return new RequestBuilder<>(this, name, requestClass, answerClass);
    }

    void checkRegistration(@NotNull String name) {
        this.network.checkNotFrozen("the packet '" + name + "' of the mod '" + this.modId + "'");
        if (name.equals(Handshake.NAME)) throw new IllegalArgumentException("The name '" + name + "' is already used for the handshake");
    }

    /**
     * Sends a packet from the client to the server it is connected to, also in singleplayer. Can get called in every thread. Does nothing on dedicated servers.
     *
     * @param packet Its class has to be exactly the registered one, subclasses don't work.
     * @return What happened to the packet. Not being connected or a server without the mod is no error, so most code can ignore this.
     * @throws IllegalArgumentException If the packet didn't get registered with {@link #serverbound(String, Class)}.
     */
    @NotNull
    public PacketSendResult sendToServer(@NotNull Object packet) {
        return this.send(this.serverbound, packet, this.maxBytesFromClients, this.network.getServerSession(this));
    }

    /**
     * Sends a packet from the server to the client of a player. Can get called in every thread.
     *
     * @param packet Its class has to be exactly the registered one, subclasses don't work.
     * @return What happened to the packet. A player without the mod is no error, so most code can ignore this.
     * @throws IllegalArgumentException If the packet didn't get registered with {@link #clientbound(String, Class)}.
     */
    @NotNull
    public PacketSendResult sendToPlayer(@NotNull ServerPlayer player, @NotNull Object packet) {
        return this.send(this.clientbound, packet, WireLimits.MAX_MESSAGE_BYTES, this.network.getPlayerSession(this, player));
    }

    @NotNull
    PacketSendResult send(@NotNull MessageRegistry<?> registry, @NotNull Object packet, int maxBytes, @Nullable ChannelSession session) {
        MessageRegistry.Outgoing<Object> type = registry.getOutgoing(packet);
        if (session == null) return PacketSendResult.NOT_CONNECTED;
        if (!session.isReady()) return PacketSendResult.NOT_INSTALLED;
        return this.encode(type, packet, maxBytes).sendTo(session);
    }

    /**
     * Sends a packet from the server to the clients of multiple players, and skips the ones that don't have the mod. Faster than calling {@link #sendToPlayer(ServerPlayer, Object)} for each player,
     * because the packet only gets converted once.
     *
     * @param players Must not change while this runs. The player lists of Minecraft can always change, so only use them in the main thread of the server. With a list of your own, this works in every
     *                thread.
     * @param packet Its class has to be exactly the registered one, subclasses don't work.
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
            if (outgoing == null) outgoing = this.encode(type, packet, WireLimits.MAX_MESSAGE_BYTES);
            if (outgoing.sendTo(session).isSent()) sent++;
        }
        return sent;
    }

    /**
     * Sends a packet from the server to the clients of all its players that have the mod. Only call this in the main thread of the server, because it goes through the player list.
     *
     * @param packet Its class has to be exactly the registered one, subclasses don't work.
     * @return How many players got the packet.
     * @throws IllegalArgumentException If the packet didn't get registered with {@link #clientbound(String, Class)}.
     */
    public int sendToAll(@NotNull MinecraftServer server, @NotNull Object packet) {
        return this.sendToPlayers(server.getPlayerList().getPlayers(), packet);
    }

    @NotNull
    private <T> OutgoingPacket encode(@NotNull MessageRegistry.Outgoing<T> type, @NotNull T packet, int maxBytes) {
        return OutgoingPacket.encode(this, type.name(), "", type.codec(), packet, maxBytes);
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
    List<CustomPacketPayload> getHandshake() {
        return this.handshake;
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
        private int protocolVersion;
        private int maxBytesFromClients = WireLimits.MAX_MESSAGE_BYTES;

        private Builder(@NotNull String modId) {
            this.modId = Objects.requireNonNull(modId);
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
         *
         * <p>The features can't change anymore after {@link #build()}, so a changed setting only counts after the game got restarted. For settings that can change while the game runs, send a packet
         * of your own in {@link #onServerReady(BiConsumer)} or {@link #onPlayerReady(BiConsumer)}, and again after every change.</p>
         *
         * @param feature 1 to 64 characters. A channel can have up to 64 different features.
         * @throws IllegalArgumentException If the feature is too long or empty, or if there are too many.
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
         * Creates the channel and registers it. Only call this once for each mod, and share the channel, for example in a static field like in the example of {@link PacketChannel}.
         *
         * <p>This has to happen while the game loads, on clients and on dedicated servers. Static fields only get filled when something uses their class for the first time, so use the class in
         * {@code onInitialize()} on Fabric or in the constructor of the {@code @Mod} class on NeoForge.</p>
         *
         * @throws IllegalStateException If the game already finished loading.
         * @throws IllegalArgumentException If the mod already has a channel.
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
