package de.keksuccino.persephone.web;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * A minimal WebSocket server that only this computer can reach. Tests take its connections and frames out of queues.
 */
final class WebSocketTestServer implements AutoCloseable {

    static final int TEXT = 1;
    static final int BINARY = 2;
    static final int CLOSE = 8;
    static final int PING = 9;
    static final int PONG = 10;

    private final ServerSocket server;
    private final List<Client> allClients = new CopyOnWriteArrayList<>();
    final BlockingQueue<Client> clients = new LinkedBlockingQueue<>();
    /** If this isn't 101, the server doesn't accept new connections. */
    volatile int status = 101;
    volatile boolean answersPings = true;
    /** NULL to not choose any. */
    volatile String subprotocol = null;

    WebSocketTestServer() throws IOException {
        this(0);
    }

    WebSocketTestServer(int port) throws IOException {
        this.server = new ServerSocket(port, 50, InetAddress.getLoopbackAddress());
        Thread.ofVirtual().start(() -> {
            while (!this.server.isClosed()) {
                try {
                    Socket socket = this.server.accept();
                    Thread.ofVirtual().start(() -> this.serve(socket));
                } catch (IOException ignored) {
                    // The server got closed
                }
            }
        });
    }

    int port() {
        return this.server.getLocalPort();
    }

    String url() {
        return "ws://127.0.0.1:" + this.port() + "/socket";
    }

    private void serve(Socket socket) {
        try (socket) {
            DataInputStream in = new DataInputStream(socket.getInputStream());
            Map<String, String> headers = readHeaders(in);
            OutputStream out = socket.getOutputStream();
            if (this.status != 101) {
                out.write(("HTTP/1.1 " + this.status + " No\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                this.clients.add(new Client(socket, headers));
                return;
            }
            byte[] key = (headers.get("Sec-WebSocket-Key") + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes(StandardCharsets.US_ASCII);
            String accept = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest(key));
            out.write(("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: " + accept + ((this.subprotocol != null) ? ("\r\nSec-WebSocket-Protocol: " + this.subprotocol) : "") + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            Client client = new Client(socket, headers);
            this.allClients.add(client);
            this.clients.add(client);
            while (true) {
                Frame frame = readFrame(in);
                if ((frame.type == PING) && this.answersPings) client.send(PONG, true, frame.data);
                client.frames.add(frame);
            }
        } catch (Exception ignored) {
            // The client is gone
        }
    }

    private static Map<String, String> readHeaders(DataInputStream in) throws IOException {
        Map<String, String> headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        ByteArrayOutputStream line = new ByteArrayOutputStream();
        while (true) {
            int b = in.readUnsignedByte();
            if (b == '\r') continue;
            if (b != '\n') {
                line.write(b);
                continue;
            }
            String text = line.toString(StandardCharsets.ISO_8859_1);
            if (text.isEmpty()) return headers;
            int colon = text.indexOf(": ");
            if (colon > 0) headers.put(text.substring(0, colon), text.substring(colon + 2));
            line.reset();
        }
    }

    private static Frame readFrame(DataInputStream in) throws IOException {
        int type = in.readUnsignedByte() & 0x0F;
        long length = in.readUnsignedByte() & 0x7F;
        if (length == 126L) length = in.readUnsignedShort();
        if (length == 127L) length = in.readLong();
        byte[] mask = in.readNBytes(4);
        byte[] data = in.readNBytes((int) length);
        for (int i = 0; i < data.length; i++) {
            data[i] ^= mask[i % 4];
        }
        return new Frame(type, data);
    }

    @Override
    public void close() throws IOException {
        this.server.close();
        for (Client client : this.allClients) {
            client.socket.close();
        }
    }

    record Frame(int type, byte[] data) {

        String text() {
            return new String(this.data, StandardCharsets.UTF_8);
        }

        int closeCode() {
            return ((this.data[0] & 0xFF) << 8) | (this.data[1] & 0xFF);
        }

    }

    static final class Client {

        private final Socket socket;
        final Map<String, String> headers;
        final BlockingQueue<Frame> frames = new LinkedBlockingQueue<>();

        private Client(Socket socket, Map<String, String> headers) {
            this.socket = socket;
            this.headers = headers;
        }

        void sendText(String text) throws IOException {
            this.send(TEXT, true, text.getBytes(StandardCharsets.UTF_8));
        }

        void sendClose(int code, String reason) throws IOException {
            byte[] text = reason.getBytes(StandardCharsets.UTF_8);
            byte[] data = new byte[text.length + 2];
            data[0] = (byte) (code >> 8);
            data[1] = (byte) code;
            System.arraycopy(text, 0, data, 2, text.length);
            this.send(CLOSE, true, data);
        }

        /**
         * @param type 0 for everything after the first part of a message.
         */
        synchronized void send(int type, boolean last, byte[] data) throws IOException {
            ByteArrayOutputStream frame = new ByteArrayOutputStream();
            frame.write((last ? 0x80 : 0) | type);
            if (data.length < 126) {
                frame.write(data.length);
            } else if (data.length < 65536) {
                frame.write(126);
                frame.write(data.length >> 8);
                frame.write(data.length);
            } else {
                frame.write(127);
                for (int shift = 56; shift >= 0; shift -= 8) {
                    frame.write((int) (((long) data.length) >> shift));
                }
            }
            frame.write(data);
            this.socket.getOutputStream().write(frame.toByteArray());
        }

        void drop() throws IOException {
            this.socket.close();
        }

    }

}
