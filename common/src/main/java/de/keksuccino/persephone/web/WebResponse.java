package de.keksuccino.persephone.web;

import com.google.gson.JsonElement;
import de.keksuccino.persephone.file.PathUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PushbackInputStream;
import java.lang.reflect.Type;
import java.net.URI;
import java.net.http.HttpHeaders;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.zip.GZIPInputStream;

/**
 * The answer of a server. At first, only its status and headers are there. The content gets loaded while reading it, so reading blocks, and it can only get read once.
 *
 * <p>Answers of {@link WebRequest#send()} always have to get closed, best with try-with-resources. Otherwise, the connection stays open until the overall timeout of the {@link WebLimits} is over,
 * or until the game exits if there is none. The {@code read} methods and closing the stream already close the answer, so this only matters for code that stops before that.
 * {@link WebRequest#fetch(Reader)} always closes it.</p>
 */
public final class WebResponse implements AutoCloseable {

    /** Error pages can be huge, but the explanation always is at the start. */
    private static final int MAX_ERROR_BODY_BYTES = 64 * 1024;
    private static final int UNPACK_BUFFER_SIZE = 16 * 1024;

    private final WebRequest request;
    private final WebMethod method;
    private final URI url;
    private final int statusCode;
    private final HttpHeaders headers;
    private final WebExchange exchange;
    private final ContentType contentType;
    @Nullable
    private InputStream stream;

    WebResponse(@NotNull WebRequest request, @NotNull WebMethod method, @NotNull URI url, int statusCode, @NotNull HttpHeaders headers, @NotNull WebExchange exchange) {
        this.request = request;
        this.method = method;
        this.url = url;
        this.statusCode = statusCode;
        this.headers = headers;
        this.exchange = exchange;
        this.contentType = ContentType.parse(this.getHeader("Content-Type"));
        if (!this.hasBody()) this.finishWithoutBody();
    }

    // ---------------------------------------- Information ----------------------------------------

    /**
     * @return The URL that really answered, which can be a different one than the requested one if the server redirected the request.
     */
    @NotNull
    public URI getUrl() {
        return this.url;
    }

    public int getStatusCode() {
        return this.statusCode;
    }

    /**
     * @return TRUE for the status codes 200 to 299. So this is also FALSE for redirects that didn't get followed, and for 304, which means that nothing changed.
     */
    public boolean isSuccessful() {
        return (this.statusCode >= 200) && (this.statusCode < 300);
    }

    /**
     * @see WebStatusException#isTemporary()
     */
    boolean hasTemporaryError() {
        return WebStatusException.isTemporary(this.statusCode);
    }

    /**
     * @see WebStatusException#getRetryDelay()
     */
    @Nullable
    Duration getRetryDelay() {
        return HeaderText.parseRetryDelay(this.getHeader("Retry-After"), Instant.now());
    }

    /**
     * @param name Upper and lower case doesn't matter.
     * @return The first value of the header, or NULL if there is none.
     */
    @Nullable
    public String getHeader(@NotNull String name) {
        return this.headers.firstValue(name).orElse(null);
    }

    @NotNull
    public Map<String, List<String>> getHeaders() {
        return this.headers.map();
    }

    /**
     * @return {@link ContentType#UNKNOWN} if the server didn't tell it.
     */
    @NotNull
    public ContentType getContentType() {
        return this.contentType;
    }

    /**
     * @return The size of the content in bytes, or -1 if the server didn't tell it, which is also the case for compressed answers.
     */
    public long getSize() {
        return this.isPacked() ? -1L : HeaderText.parseLength(this.headers);
    }

    /**
     * @return NULL if the server didn't tell it.
     */
    @Nullable
    public Instant getLastModified() {
        return HeaderText.parseDate(this.getHeader("Last-Modified"));
    }

    /**
     * @return The name the content should have as file. It always is a valid file name and never a path, no matter what the server sent.
     */
    @NotNull
    public String getFileName() {
        String fileName = ContentDisposition.parseFileName(this.getHeader("Content-Disposition"));
        // Some servers send whole paths
        if (fileName != null) fileName = fileName.substring(Math.max(fileName.lastIndexOf('/'), fileName.lastIndexOf('\\')) + 1).strip();
        if ((fileName != null) && !fileName.isEmpty()) return PathUtils.sanitizeFileName(fileName);
        fileName = Objects.requireNonNullElse(WebUrls.getFileName(this.url), "download");
        String extension = this.contentType.getExtension();
        if (PathUtils.getExtension(fileName).isEmpty() && (extension != null)) fileName += "." + extension;
        return PathUtils.sanitizeFileName(fileName);
    }

    // ---------------------------------------- Reading ----------------------------------------

    /**
     * Makes sure that the answer isn't an error page. Call this after {@link WebRequest#send()} and before reading, because the {@code read} methods return error pages like normal content.
     * {@link WebRequest#fetch(Reader)} already does this.
     *
     * @return This response.
     * @throws WebStatusException If {@link #isSuccessful()} is FALSE. Has the start of the error page in it, and closes the response.
     */
    @NotNull
    public WebResponse requireSuccess() throws IOException {
        if (this.isSuccessful()) return this;
        String body = "";
        try (this) {
            byte[] bytes = this.openStream().readNBytes(MAX_ERROR_BODY_BYTES);
            body = new WebContent(this.url, bytes, this.contentType, null, null).text();
        } catch (IOException ignored) {
            // The status is more important than the error page
        }
        throw new WebStatusException(this.method, this.url, this.statusCode, body, this.getRetryDelay());
    }

    /**
     * Opens the content without loading all of it into the memory. Reading from the stream blocks until the next data arrives. Compressed answers get unpacked automatically. Closing the stream also
     * closes the response, and the other way around, so only one of them has to get closed.
     *
     * @throws WebSizeLimitException If it is already clear that the content is bigger than allowed. Otherwise, reading from the stream throws this at some point.
     */
    @NotNull
    public InputStream openStream() throws IOException {
        if (this.stream != null) return this.stream;
        if (!this.hasBody()) return this.stream = InputStream.nullInputStream();
        long maxBytes = this.request.limits.maxBytes();
        if (this.getSize() > maxBytes) {
            this.close();
            throw new WebSizeLimitException(this.url, maxBytes);
        }
        InputStream in = this.exchange.openBody();
        if (this.isPacked()) in = new UnpackingStream(in);
        if (maxBytes < Long.MAX_VALUE) in = new LimitedStream(in, maxBytes);
        return this.stream = in;
    }

    /**
     * Loads the whole content into the memory and closes the response. Blocks until everything is there.
     *
     * @throws IOException If the connection breaks, or if the content is bigger or takes longer than the limits of the request allow.
     */
    public byte @NotNull [] readBytes() throws IOException {
        try (this) {
            return this.openStream().readAllBytes();
        }
    }

    /**
     * Loads the whole content into the memory, together with the information about it, and closes the response. Blocks until everything is there.
     *
     * @throws IOException If the connection breaks, or if the content is bigger or takes longer than the limits of the request allow.
     */
    @NotNull
    public WebContent readContent() throws IOException {
        return new WebContent(this.url, this.readBytes(), this.contentType, this.getHeader("ETag"), this.getHeader("Last-Modified"));
    }

    /**
     * Loads the whole content as text and closes the response. Blocks until everything is there. Uses the encoding the server told, or UTF-8 if it didn't tell one.
     *
     * @throws IOException If the connection breaks, or if the content is bigger or takes longer than the limits of the request allow.
     */
    @NotNull
    public String readText() throws IOException {
        return this.readContent().text();
    }

    /**
     * Loads the whole content as text, splits it into lines and closes the response. Blocks until everything is there.
     *
     * @return A mutable list with all lines of the {@link #readText() text}.
     * @throws IOException If the connection breaks, or if the content is bigger or takes longer than the limits of the request allow.
     */
    @NotNull
    public List<String> readLines() throws IOException {
        return this.readContent().lines();
    }

    /**
     * Loads the whole content as JSON and closes the response. Blocks until everything is there.
     *
     * @throws IOException If the content is empty or no valid JSON, if the connection breaks, or if the content is bigger or takes longer than the limits of the request allow.
     */
    @NotNull
    public JsonElement readJson() throws IOException {
        return this.readContent().json();
    }

    /**
     * Loads the whole content as JSON, turns it into an object and closes the response. Blocks until everything is there.
     *
     * @throws IOException If the content is empty, no valid JSON or doesn't fit to the type, if the connection breaks, or if the content is bigger or takes longer than the limits of the request
     * allow.
     */
    @NotNull
    public <T> T readJson(@NotNull Type type) throws IOException {
        return this.readContent().json(type);
    }

    /**
     * @see WebExchange#discard(long)
     */
    void discard() {
        this.exchange.discard(HeaderText.parseLength(this.headers));
    }

    /**
     * Ends the request. Does nothing if everything got read already.
     */
    @Override
    public void close() {
        this.exchange.close();
    }

    /**
     * Reading to the end instead of only closing the exchange lets the next request use the same connection.
     */
    private void finishWithoutBody() {
        try (InputStream in = this.exchange.openBody()) {
            in.read();
        } catch (IOException ignored) {
            // There is nothing to read anyway
        }
    }

    private boolean hasBody() {
        return (this.method != WebMethod.HEAD) && (this.statusCode != 204) && (this.statusCode != 304);
    }

    /**
     * Some servers send compressed answers even if nobody asked for them. If the request has an own {@code Accept-Encoding} header, the caller gets the packed data and has to unpack it by itself.
     * Files like {@code .tar.gz} stay packed in downloads, see {@link #isPackedFile()}.
     *
     * @return If the content is packed with gzip and {@link #openStream()} has to unpack it.
     */
    boolean isPacked() {
        String encoding = this.getHeader("Content-Encoding");
        boolean gzip = (encoding != null) && (encoding.strip().equalsIgnoreCase("gzip") || encoding.strip().equalsIgnoreCase("x-gzip"));
        return gzip && !this.request.headers.containsKey(WebRequest.ACCEPT_ENCODING) && (this.request.allowsCompression || !this.isPackedFile());
    }

    /**
     * Some servers say that files like {@code .tar.gz} are compressed answers, but the file itself is what should get downloaded.
     */
    private boolean isPackedFile() {
        String extension = WebUrls.getExtension(this.url);
        return extension.equals("gz") || extension.equals("tgz") || this.contentType.is("application/gzip") || this.contentType.is("application/x-gzip");
    }

    /**
     * Unpacks gzip. Java's own stream already reads when it gets created, and fails if there is nothing, but servers can also say that an empty answer is compressed.
     *
     * <p>Packed data can have multiple parts. After every part, Java asks how much data is available to find out if there is another one, but for a connection, the answer only tells what arrived
     * already. So this waits for the next byte or the end instead. Reaching the real end also is what lets the next request use the same connection.</p>
     */
    private static final class UnpackingStream extends InputStream {

        private final PushbackInputStream packed;
        @Nullable
        private InputStream unpacked;

        private UnpackingStream(@NotNull InputStream packed) {
            this.packed = new PushbackInputStream(packed) {

                @Override
                public int available() throws IOException {
                    int next = this.read();
                    if (next == -1) return 0;
                    this.unread(next);
                    return Math.max(1, super.available());
                }

            };
        }

        @NotNull
        private InputStream getUnpacked() throws IOException {
            if (this.unpacked == null) {
                int first = this.packed.read();
                if (first != -1) this.packed.unread(first);
                this.unpacked = (first != -1) ? new GZIPInputStream(this.packed, UNPACK_BUFFER_SIZE) : InputStream.nullInputStream();
            }
            return this.unpacked;
        }

        @Override
        public int read() throws IOException {
            return this.getUnpacked().read();
        }

        @Override
        public int read(byte @NotNull [] buffer, int offset, int length) throws IOException {
            return this.getUnpacked().read(buffer, offset, length);
        }

        @Override
        public int available() throws IOException {
            return (this.unpacked != null) ? this.unpacked.available() : 0;
        }

        @Override
        public void close() throws IOException {
            this.packed.close();
        }

    }

    /**
     * Fails as soon as there is more data than allowed.
     */
    private final class LimitedStream extends FilterInputStream {

        private final long maxBytes;
        private long remainingBytes;

        private LimitedStream(@NotNull InputStream in, long maxBytes) {
            super(in);
            this.maxBytes = maxBytes;
            this.remainingBytes = maxBytes;
        }

        @Override
        public int read() throws IOException {
            this.requireLimit();
            int value = super.read();
            if (value != -1) this.count(1);
            return value;
        }

        @Override
        public int read(byte @NotNull [] buffer, int offset, int length) throws IOException {
            this.requireLimit();
            // Reads one byte more than allowed, because only that shows if there is more
            int read = super.read(buffer, offset, (int) Math.min(length, this.remainingBytes + 1L));
            if (read > 0) this.count(read);
            return read;
        }

        private void count(int read) throws IOException {
            this.remainingBytes -= read;
            if (this.remainingBytes < 0L) WebResponse.this.close();
            this.requireLimit();
        }

        private void requireLimit() throws IOException {
            if (this.remainingBytes < 0L) throw new WebSizeLimitException(WebResponse.this.url, this.maxBytes);
        }

        @Override
        public long skip(long count) throws IOException {
            // The normal implementation would skip bytes without counting them
            return this.readNBytes((int) Math.clamp(count, 0L, UNPACK_BUFFER_SIZE)).length;
        }

        @Override
        public boolean markSupported() {
            return false;
        }

    }

    /**
     * Turns the answer into something useful, like {@code WebResponse::readText}. Must never return the response or its stream, because {@link WebRequest#fetch(Reader)} closes both right after
     * that.
     */
    @FunctionalInterface
    public interface Reader<T> {

        T read(@NotNull WebResponse response) throws IOException;

    }

}
