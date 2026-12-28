package de.keksuccino.persephone.networking;

import de.keksuccino.persephone.networking.wire.WireLimits;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class PacketChannelTest {

    private final List<String> onClient = new ArrayList<>();
    private final List<String> onServer = new ArrayList<>();

    @Test
    void bothSidesTellEachOtherThatTheyHaveTheMod() {
        List<String> ready = new ArrayList<>();
        PacketChannel.Builder client = PacketChannel.builder("test").protocolVersion(3).feature("sounds").onServerReady((connection, server) -> ready.add("server " + server));
        PacketChannel.Builder server = PacketChannel.builder("test").protocolVersion(4).onPlayerReady((player, info) -> ready.add("player " + info));
        TestConnection connection = this.connect(client, server);
        assertEquals(PacketSendResult.NOT_CONNECTED, connection.client.sendToServer(new Text("a")));

        connection.join();
        assertFalse(connection.client.isServerReady());
        assertEquals(PacketSendResult.NOT_INSTALLED, connection.client.sendToServer(new Text("a")));
        assertEquals(PacketSendResult.NOT_INSTALLED, connection.sendToClient(new Text("a")));

        connection.deliver();
        assertEquals(new PacketPeer(4, Set.of()), connection.client.getServerInfo());
        assertEquals(new PacketPeer(3, Set.of("sounds")), connection.serverSession().getPeer());
        assertEquals(Set.of("server " + new PacketPeer(4, Set.of()), "player " + new PacketPeer(3, Set.of("sounds"))), Set.copyOf(ready));
        assertEquals(2, ready.size());

        assertEquals(PacketSendResult.SENT, connection.client.sendToServer(new Text("ü😀")));
        assertEquals(PacketSendResult.SENT, connection.sendToClient(new Text("b")));
        connection.deliver();
        assertEquals(List.of("ü😀"), this.onServer);
        assertEquals(List.of("b"), this.onClient);
    }

    /**
     * The expected bytes come from the last FancyMenu version with its own networking code. Clients and servers with it have to be able to talk to newer ones.
     */
    @Test
    void channelsCanStayCompatibleToOldNetworkingCode() {
        PacketChannel channel = PacketChannel.builder("fancymenu").payloadIds(Identifier.parse("fancymenu:fancymenu_bridge_packet"), Identifier.parse("fancymenu:fancymenu_bridge_chunk")).handshakeName("fancymenu_handshake").neoForgeVersion("fancymenu").build(new PacketNetwork(() -> 0L, Runnable::run));
        assertEquals("fancymenu:fancymenu_bridge_packet", channel.getPayloadFormat().messageType().id().toString());
        assertEquals("fancymenu:fancymenu_bridge_chunk", channel.getPayloadFormat().chunkType().id().toString());
        assertEquals("fancymenu", channel.getPayloadFormat().neoForgeVersion());

        TestConnection connection = this.connect(PacketChannel.builder("test").handshakeName("fancymenu_handshake"), PacketChannel.builder("test").handshakeName("fancymenu_handshake")).join();
        String handshake = "2f66616e63796d656e755f68616e647368616b653a7b2262726964676550726f746f636f6c56657273696f6e223a317d";
        assertEquals("06736572766572" + handshake, HexFormat.of().formatHex(connection.toServer.sent.getFirst()));
        assertEquals("06636c69656e74" + handshake, HexFormat.of().formatHex(connection.toClient.sent.getFirst()));

        connection.deliver();
        connection.client.sendToServer(new Text("<b>&'ü"));
        connection.client.sendToServer(new Text(null));
        byte[] packet = connection.toServer.sent.get(1);
        assertEquals("text:{\"value\":\"\\u003cb\\u003e\\u0026\\u0027ü\"}", new String(packet, 8, packet.length - 8, StandardCharsets.UTF_8));
        assertEquals("06736572766572" + "07" + "746578743a7b7d", HexFormat.of().formatHex(connection.toServer.sent.get(2)));
    }

    @Test
    void nothingEverGetsSentToOthersWithoutTheMod() {
        TestConnection connection = this.connect();
        connection.toServer.receiverKnowsPayloads = false;
        connection.toClient.receiverKnowsPayloads = false;
        connection.join().deliver();

        assertFalse(connection.client.isServerReady());
        assertEquals(PacketSendResult.NOT_INSTALLED, connection.client.sendToServer(new Text("a")));
        assertEquals(PacketSendResult.NOT_INSTALLED, connection.sendToClient(new Text("a")));
        assertTrue(connection.toServer.sent.isEmpty());
        assertTrue(connection.toClient.sent.isEmpty());
    }

    @Test
    void handshakeGetsSentLaterIfItWasntPossibleWhenJoining() {
        TestConnection connection = this.connect();
        connection.toServer.receiverKnowsPayloads = false;
        connection.join();
        connection.deliver();
        assertTrue(connection.client.isServerReady());
        assertFalse(connection.serverSession().isReady());

        connection.toServer.receiverKnowsPayloads = true;
        assertEquals(PacketSendResult.SENT, connection.client.sendToServer(new Text("a")));
        connection.deliver();
        assertTrue(connection.serverSession().isReady());
        assertEquals(List.of("a"), this.onServer);
    }

    @Test
    void largePacketsArriveCompleteAndInOrder() {
        TestConnection connection = this.connect().join();
        connection.deliver();
        String large = "€😀".repeat(300_000);
        connection.client.sendToServer(new Text("before"));
        assertEquals(PacketSendResult.SENT, connection.client.sendToServer(new Text(large)));
        connection.client.sendToServer(new Text("after"));
        assertEquals(PacketSendResult.SENT, connection.sendToClient(new Text(large)));
        connection.deliver();
        assertEquals(List.of("before", large, "after"), this.onServer);
        assertEquals(List.of(large), this.onClient);
    }

    @Test
    void packetsHaveASizeLimit() {
        TestConnection connection = this.connect(PacketChannel.builder("test"), PacketChannel.builder("test").maxBytesFromClients(40_000)).join();
        connection.deliver();
        assertEquals(PacketSendResult.TOO_LARGE, connection.client.sendToServer(new Text("x".repeat(WireLimits.MAX_MESSAGE_BYTES))));

        // A client that doesn't know the limit of the server
        connection.client.sendToServer(new Text("x".repeat(40_000)));
        connection.client.sendToServer(new Text("x".repeat(39_000)));
        connection.sendToClient(new Text("x".repeat(50_000)));
        connection.deliver();
        assertEquals(List.of("x".repeat(39_000)), this.onServer);
        assertEquals(1, this.onClient.size());
    }

    @Test
    void oldVersionsOnlyGetSmallPackets() {
        TestConnection connection = this.connect();
        connection.toClient.receiverKnowsPayloads = false;
        connection.join();
        connection.sendRawToClient("handshake:{}");
        connection.deliver();
        connection.toServer.sent.clear();

        assertEquals(PacketSendResult.TOO_LARGE, connection.client.sendToServer(new Text("x".repeat(WireLimits.MAX_SINGLE_MESSAGE_BYTES))));
        assertTrue(connection.toServer.sent.isEmpty());
        assertEquals(PacketSendResult.SENT, connection.client.sendToServer(new Text("small")));
    }

    @Test
    void textThatCantGetSentFailsWithoutException() {
        TestConnection connection = this.connect().join();
        connection.deliver();
        assertEquals(PacketSendResult.FAILED, connection.client.sendToServer(new Text("half emoji \uD83D")));
        assertEquals(PacketSendResult.FAILED, connection.client.sendToServer(new Unsendable(Double.NaN)));
        connection.deliver();
        assertTrue(this.onServer.isEmpty());
    }

    @Test
    void clientsCantRunPacketsThatAreOnlyForClients() {
        TestConnection connection = this.connect();
        connection.server.clientbound("only_client", OnlyClient.class).register((packet, source) -> this.onClient.add("only_client"));
        connection.join().deliver();
        connection.sendRawToServer("only_client:{}");
        connection.deliver();
        assertTrue(this.onClient.isEmpty());
        assertThrows(IllegalArgumentException.class, () -> connection.server.sendToServer(new OnlyClient()));
    }

    @Test
    void nothingTheOtherSideSendsCanBreakTheReceiver() {
        TestConnection connection = this.connect();
        connection.server.serverbound("exception", Failing.class).register((packet, player) -> {
            throw new IOException("Test");
        });
        connection.server.serverbound("missing_class", Failing2.class).register((packet, player) -> {
            throw new NoClassDefFoundError("Test");
        });
        connection.server.serverbound("overflow", Failing3.class).register((packet, player) -> {
            throw new StackOverflowError();
        });
        connection.join().deliver();
        for (String message : List.of("", ":", "text", "text:", "text:null", "text:[", "text:[]", "text:{\"value\":" + "[".repeat(20_000), "unknown:{}", "unknown\n\u0000:{}", "exception:{}", "missing_class:{}", "overflow:{}")) {
            connection.sendRawToServer(message);
        }
        connection.sendRawToServer("text:{\"value\":\"still works\"}");
        connection.deliver();
        assertEquals(List.of("still works"), this.onServer);
    }

    @Test
    void invalidHandshakesAreLimited() {
        TestConnection connection = this.connect();
        connection.toServer.receiverKnowsPayloads = false;
        connection.join();
        for (int i = 0; i < 10; i++) connection.sendRawToServer("handshake:nonsense");
        connection.sendRawToServer("handshake:{}");
        connection.deliver();
        assertFalse(connection.serverSession().isReady());

        connection.addSeconds(3.0D);
        connection.sendRawToServer("handshake:{}");
        connection.deliver();
        assertTrue(connection.serverSession().isReady());
    }

    @Test
    void onlyTheFirstHandshakeCounts() {
        List<PacketPeer> ready = new ArrayList<>();
        TestConnection connection = this.connect(PacketChannel.builder("test"), PacketChannel.builder("test").onPlayerReady((player, info) -> ready.add(info))).join();
        connection.deliver();
        connection.addSeconds(100.0D);
        connection.sendRawToServer("handshake:{\"protocolVersion\":9}");
        connection.deliver();
        assertEquals(List.of(new PacketPeer(0, Set.of())), ready);
        assertEquals(0, connection.serverSession().getPeer().protocolVersion());
        // Both sides only send one, even if the other one gets repeated
        assertEquals(1, connection.toClient.sent.size());
    }

    @Test
    void failingReadyListenersDontStopOtherOnes() {
        List<String> ready = new ArrayList<>();
        PacketChannel.Builder server = PacketChannel.builder("test").onPlayerReady((player, info) -> {
            throw new IllegalStateException("Test");
        }).onPlayerReady((player, info) -> ready.add("second"));
        this.connect(PacketChannel.builder("test"), server).join().deliver();
        assertEquals(List.of("second"), ready);
    }

    @Test
    void packetsCanHaveARateLimit() {
        TestConnection connection = this.connect();
        connection.client.serverbound("limited", OnlyClient.class).register((packet, player) -> {
        });
        connection.server.serverbound("limited", OnlyClient.class).maxPerSecond(3).register((packet, player) -> this.onServer.add("limited"));
        connection.join().deliver();
        for (int i = 0; i < 10; i++) connection.client.sendToServer(new OnlyClient());
        connection.client.sendToServer(new Text("not limited"));
        connection.deliver();
        assertEquals(List.of("limited", "limited", "limited", "not limited"), this.onServer);

        connection.addSeconds(1.0D);
        for (int i = 0; i < 10; i++) connection.client.sendToServer(new OnlyClient());
        connection.deliver();
        assertEquals(7, this.onServer.size());
    }

    @Test
    void serverIgnoresClientsThatSendTooMuch() {
        TestConnection connection = this.connect().join();
        connection.deliver();
        Text large = new Text("x".repeat(4 * 1024 * 1024));
        // The burst is 128 MiB, and every packet counts a bit more than its size
        assertEquals(31, this.countReceived(36, connection, () -> connection.client.sendToServer(large), this.onServer));
        // 16 MiB get added per second
        connection.addSeconds(1.0D);
        assertEquals(4, this.countReceived(8, connection, () -> connection.client.sendToServer(large), this.onServer));
        // Clients have no such limit
        assertEquals(36, this.countReceived(36, connection, () -> connection.sendToClient(large), this.onClient));
    }

    /**
     * Forgets every packet right after it arrived, because hundreds of megabytes don't fit into the memory of the tests.
     */
    private int countReceived(int packets, TestConnection connection, Runnable sender, List<String> receiver) {
        int received = 0;
        for (int i = 0; i < packets; i++) {
            sender.run();
            connection.deliver();
            received += receiver.size();
            receiver.clear();
            connection.toServer.sent.clear();
            connection.toClient.sent.clear();
        }
        return received;
    }

    @Test
    void newConnectionsStartFromZero() {
        TestConnection connection = this.connect().join();
        connection.deliver();
        Object oldListener = connection.clientListener;
        connection.serverNetwork.removePlayer(connection.serverListener);
        connection.join();
        assertFalse(connection.client.isServerReady());
        assertFalse(connection.serverSession().isReady());

        // The end of the old connection can get noticed after joining again
        connection.clientNetwork.onServerLeft(oldListener);
        connection.deliver();
        assertTrue(connection.client.isServerReady());
        assertTrue(connection.serverSession().isReady());

        connection.clientNetwork.onServerLeft(connection.clientListener);
        assertFalse(connection.client.isServerReady());
        assertEquals(PacketSendResult.NOT_CONNECTED, connection.client.sendToServer(new Text("a")));
    }

    @Test
    void payloadsOfOldConnectionsGetIgnored() {
        TestConnection connection = this.connect().join();
        connection.sendRawToClient("text:{\"value\":\"old\"}");
        connection.clientListener = new Object();
        connection.deliver();
        assertFalse(connection.client.isServerReady());
        assertTrue(this.onClient.isEmpty());
    }

    @Test
    void stoppingAServerOnlyRemovesItsOwnPlayers() {
        TestConnection connection = this.connect().join();
        connection.deliver();
        Object otherListener = new Object();
        Object otherServer = new Object();
        connection.serverNetwork.addPlayer(otherListener, otherServer, connection.toClient, "Other");

        ChannelSession session = connection.serverSession();
        connection.serverNetwork.removePlayersOf(connection.minecraftServer);
        assertNull(connection.serverSession());
        assertEquals(PacketSendResult.NOT_CONNECTED, session.send(List.of()));
        assertNull(session.getPeer());
        assertNotNull(connection.serverNetwork.getPlayerSession(connection.server, otherListener));
    }

    @Test
    void playersAreKnownByIdentity() {
        TestConnection connection = this.connect();
        List<Integer> first = new ArrayList<>(List.of(1));
        List<Integer> second = new ArrayList<>(List.of(1));
        connection.serverNetwork.addPlayer(first, connection.minecraftServer, connection.toClient, "First");
        assertNull(connection.serverNetwork.getPlayerSession(connection.server, (Object) second));
        connection.serverNetwork.addPlayer(second, connection.minecraftServer, connection.toClient, "Second");
        assertNotSame(connection.serverNetwork.getPlayerSession(connection.server, (Object) first), connection.serverNetwork.getPlayerSession(connection.server, (Object) second));
    }

    @Test
    void wrongRegistrationsFailWithAnException() {
        PacketNetwork network = new PacketNetwork(() -> 0L, Runnable::run);
        PacketChannel channel = PacketChannel.builder("test").build(network);
        channel.clientbound("a", Text.class).register((packet, connection) -> {
        });
        // Names and classes only have to be unique for each direction
        channel.serverbound("a", Text.class).register((packet, player) -> {
        });
        assertThrows(IllegalArgumentException.class, () -> channel.clientbound("a", OnlyClient.class).register((packet, connection) -> {
        }));
        assertThrows(IllegalArgumentException.class, () -> channel.clientbound("b", Text.class).register((packet, connection) -> {
        }));
        for (String name : List.of("", "a:b", "handshake")) {
            assertThrows(IllegalArgumentException.class, () -> channel.clientbound(name, OnlyClient.class).register((packet, connection) -> {
            }));
        }
        assertThrows(IllegalArgumentException.class, () -> PacketChannel.builder("test").build(network));
        assertThrows(IllegalArgumentException.class, () -> PacketChannel.builder("other").payloadIds(Identifier.parse("other:a"), Identifier.parse("test:packet")).build(network));
        assertThrows(IllegalArgumentException.class, () -> channel.sendToServer("not a packet"));
    }

    @Test
    void nothingCanGetRegisteredAfterTheGameLoaded() {
        PacketNetwork network = new PacketNetwork(() -> 0L, Runnable::run);
        PacketChannel channel = PacketChannel.builder("test").build(network);
        assertEquals(List.of(channel), network.freeze());
        assertEquals(List.of(), network.freeze());
        assertThrows(IllegalStateException.class, () -> PacketChannel.builder("late").build(network));
        assertThrows(IllegalStateException.class, () -> channel.clientbound("a", Text.class).register((packet, connection) -> {
        }));
        assertThrows(IllegalStateException.class, () -> channel.request("b", Text.class, Text.class).register((request, player) -> request));
    }

    private TestConnection connect() {
        return this.connect(PacketChannel.builder("test"), PacketChannel.builder("test"));
    }

    private TestConnection connect(PacketChannel.Builder client, PacketChannel.Builder server) {
        TestConnection connection = new TestConnection(client, server);
        for (PacketChannel channel : List.of(connection.client, connection.server)) {
            channel.clientbound("text", Text.class).register((packet, source) -> this.onClient.add(packet.value()));
            channel.serverbound("text", Text.class).register((packet, player) -> this.onServer.add(packet.value()));
            channel.serverbound("unsendable", Unsendable.class).register((packet, player) -> this.onServer.add("unsendable"));
        }
        return connection;
    }

    private record Text(String value) {
    }

    private record Unsendable(double value) {
    }

    private record OnlyClient() {
    }

    private record Failing() {
    }

    private record Failing2() {
    }

    private record Failing3() {
    }

}
