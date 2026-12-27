package de.keksuccino.persephone.web;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.GZIPOutputStream;

/**
 * A small web server that only this computer can reach.
 */
public final class WebTestServer implements AutoCloseable {

    private final HttpServer server;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    /** Everything that got requested so far, in the right order. */
    public final List<Request> requests = new CopyOnWriteArrayList<>();

    public WebTestServer() throws IOException {
        this.server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        this.server.setExecutor(this.executor);
        this.server.start();
    }

    /**
     * @param path Also handles everything that starts with this path.
     */
    public WebTestServer on(String path, HttpHandler handler) {
        this.server.createContext(path, exchange -> {
            byte[] body = exchange.getRequestBody().readAllBytes();
            this.requests.add(new Request(exchange.getRequestMethod(), exchange.getRequestURI().toString(), Map.copyOf(exchange.getRequestHeaders()), body));
            try (exchange) {
                handler.handle(exchange);
            }
        });
        return this;
    }

    public WebTestServer onText(String path, String text) {
        return this.on(path, exchange -> respond(exchange, 200, text));
    }

    public String url(String path) {
        return "http://127.0.0.1:" + this.server.getAddress().getPort() + path;
    }

    public Request lastRequest() {
        return this.requests.getLast();
    }

    public static void respond(HttpExchange exchange, int status, String text) throws IOException {
        respond(exchange, status, text.getBytes(StandardCharsets.UTF_8));
    }

    public static void respond(HttpExchange exchange, int status, byte[] body) throws IOException {
        boolean empty = (body.length == 0) || exchange.getRequestMethod().equals("HEAD");
        if (exchange.getRequestMethod().equals("HEAD")) exchange.getResponseHeaders().set("Content-Length", String.valueOf(body.length));
        exchange.sendResponseHeaders(status, empty ? -1 : body.length);
        if (!empty) exchange.getResponseBody().write(body);
    }

    static void redirect(HttpExchange exchange, int status, String target) throws IOException {
        exchange.getResponseHeaders().set("Location", target);
        respond(exchange, status, "");
    }

    static byte[] gzip(byte[] data) throws IOException {
        ByteArrayOutputStream packed = new ByteArrayOutputStream();
        try (GZIPOutputStream out = new GZIPOutputStream(packed)) {
            out.write(data);
        }
        return packed.toByteArray();
    }

    @Override
    public void close() {
        this.server.stop(0);
        this.executor.shutdownNow();
    }

    public record Request(String method, String uri, Map<String, List<String>> headers, byte[] body) {

        /**
         * @return NULL if there is no such header.
         */
        public String header(String name) {
            return this.headers.entrySet().stream().filter(header -> header.getKey().equalsIgnoreCase(name)).map(header -> header.getValue().getFirst()).findFirst().orElse(null);
        }

        public String text() {
            return new String(this.body, StandardCharsets.UTF_8);
        }

    }

}
