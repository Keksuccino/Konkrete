package de.keksuccino.persephone.web;

import de.keksuccino.persephone.file.FileUtils;
import de.keksuccino.persephone.file.HashAlgorithm;
import de.keksuccino.persephone.file.PathUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Keeps web content on the drive, so it is there right away on the next launch, and also without an internet connection. There are two ways to use it:
 *
 * <pre>{@code
 * WebDiskCache diskCache = new WebDiskCache(directory, 50L * 1024L * 1024L);
 *
 * // For everything that gets shown or used again and again. The WebCache does everything in the background and never blocks.
 * WebCache<String> cache = WebCache.builder(WebContent::text).diskCache(diskCache).build();
 * String text = cache.get(url);
 *
 * // For content that is only needed once. Blocks, so never do this in the main thread.
 * WebContent content = diskCache.fetch(WebRequest.get(url).limits(WebLimits.TEXT), Duration.ofDays(1L));
 * }</pre>
 *
 * <p>All methods in here block, because they work with files, and {@link #fetch(WebRequest, Duration)} also waits for the server. Only creating the cache doesn't.</p>
 *
 * <p><b>Don't use this for answers that depend on a login</b>, because the cache only looks at the URL, so one account would get to see the content of another one.</p>
 *
 * <p>Every URL has one file with the content and everything that is needed to ask the server if it is still up to date. The modification time of the file is the last time the server confirmed
 * that.</p>
 */
public final class WebDiskCache {

    private static final Logger LOGGER = LogManager.getLogger();

    private static final String FILE_EXTENSION = "webcache";
    /** The first bytes of every file. Has to change if the format changes, so old files don't get read anymore. */
    private static final int FORMAT = 0x50574301;
    /** Only a rough estimation of everything that is in a file in addition to the content. */
    private static final long MAX_HEADER_SIZE = 256L;
    /** If the game crashed while writing a file, a temporary one stays in the directory. */
    private static final Duration MAX_TEMP_FILE_AGE = Duration.ofDays(1L);

    private final Path directory;
    private final long maxBytes;
    /** An estimation, so not every new file has to look at the size of all other files. Negative until the first time. */
    private final AtomicLong estimatedBytes = new AtomicLong(-1L);

    /**
     * @param directory Only the cache should use this directory. Gets created when it is needed.
     * @param maxBytes If all files together get bigger than this, the ones that the server didn't confirm for the longest time get deleted.
     */
    public WebDiskCache(@NotNull Path directory, long maxBytes) {
        this.directory = directory;
        this.maxBytes = Math.max(0L, maxBytes);
    }

    /**
     * Gets the content from the drive if it is new enough. Otherwise asks the server if there is something newer, and falls back to the old content on the drive if that fails, for example without
     * an internet connection. Blocks until all of that is done, so never use this in the main thread.
     *
     * @param request Has to be a normal {@code GET} request.
     * @param maxAge How long to use the content on the drive without asking the server. With {@link Duration#ZERO}, it always asks, but only downloads the content again if it changed.
     * @throws IOException If there is nothing on the drive and loading it fails, if the content doesn't exist on the server anymore, or if the request got stopped.
     */
    @NotNull
    public WebContent fetch(@NotNull WebRequest request, @NotNull Duration maxAge) throws IOException {
        if (request.method != WebMethod.GET) throw new IllegalArgumentException("Only GET requests can get cached");
        String url = request.buildUrl().toString();
        WebContent cached = this.read(url);
        if ((cached != null) && isNewerThan(this.getFile(url), maxAge)) return cached;
        try {
            WebContent content = this.fetchIfChanged(request, url, cached);
            if (content == null) return Objects.requireNonNull(cached);
            this.store(url, content);
            return content;
        } catch (IOException ex) {
            if ((cached == null) || isMissing(ex) || WebFailures.isStopped(ex)) throw ex;
            LOGGER.debug("[PERSEPHONE] Using old content from the web cache, because the server can't be reached: {}", WebUrls.hideSecrets(cached.url()), ex);
            return cached;
        }
    }

    /**
     * Asks the server for something newer and keeps the file up to date, except for storing new content.
     *
     * @param url The complete URL of the request.
     * @param known The version that is there already, or NULL if there is none.
     * @return NULL if the known version still is up to date.
     */
    @Nullable
    WebContent fetchIfChanged(@NotNull WebRequest request, @NotNull String url, @Nullable WebContent known) throws IOException {
        try {
            WebContent content = request.fetchIfChanged(known);
            if (content == null) this.confirm(url);
            return content;
        } catch (IOException ex) {
            if (isMissing(ex)) this.delete(url);
            throw ex;
        }
    }

    /**
     * @return If the server is there but the content isn't anymore.
     */
    private static boolean isMissing(@NotNull IOException failure) {
        return (failure instanceof WebStatusException statusFailure) && ((statusFailure.getStatusCode() == 404) || (statusFailure.getStatusCode() == 410));
    }

    /**
     * Reads the content from the drive. Never connects to the server.
     *
     * @param url The complete URL, including all parameters that got added with {@link WebRequest#query(String, Object)}, in the same order. Otherwise, this finds nothing.
     * @return The content on the drive, no matter how old it is, or NULL if there is none or its file is broken.
     */
    @Nullable
    public WebContent read(@NotNull String url) {
        Path file = this.getFile(url);
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
            if (in.readInt() != FORMAT) return null;
            URI finalUrl = URI.create(in.readUTF());
            ContentType contentType = ContentType.parse(in.readUTF());
            String etag = in.readUTF();
            String lastModified = in.readUTF();
            byte[] bytes = in.readAllBytes();
            return new WebContent(finalUrl, bytes, contentType, etag.isEmpty() ? null : etag, lastModified.isEmpty() ? null : lastModified);
        } catch (NoSuchFileException ex) {
            return null;
        } catch (IOException | IllegalArgumentException ex) {
            LOGGER.warn("[PERSEPHONE] Failed to read from the web cache: {}", file, ex);
            return null;
        }
    }

    /**
     * Only logs failures, because everything still works without the cache.
     */
    void store(@NotNull String url, @NotNull WebContent content) {
        // Otherwise, everything else would have to get deleted, and then the file itself
        if ((content.bytes().length + MAX_HEADER_SIZE) > this.maxBytes) return;
        Path file = this.getFile(url);
        try {
            FileUtils.write(file, stream -> {
                DataOutputStream out = new DataOutputStream(stream);
                out.writeInt(FORMAT);
                out.writeUTF(content.url().toString());
                out.writeUTF(content.contentType().toString());
                out.writeUTF((content.etag() != null) ? content.etag() : "");
                out.writeUTF((content.lastModified() != null) ? content.lastModified() : "");
                out.write(content.bytes());
                out.flush();
            });
            this.limitSize(content.bytes().length);
        } catch (IOException ex) {
            LOGGER.warn("[PERSEPHONE] Failed to write to the web cache: {}", file, ex);
        }
    }

    // ---------------------------------------- Cleaning up ----------------------------------------

    /**
     * Deletes the content of a URL from the drive. A {@link WebCache} can still have it in the memory.
     *
     * @param url The complete URL, including all parameters that got added with {@link WebRequest#query(String, Object)}, in the same order. Otherwise, nothing gets deleted.
     */
    public void delete(@NotNull String url) {
        FileUtils.deleteQuietly(this.getFile(url));
    }

    /**
     * Deletes the content of all URLs from the drive. A {@link WebCache} can still have it in the memory.
     */
    public void clear() {
        this.deleteFiles(Set.of());
    }

    /**
     * Deletes everything except for the content of these URLs. Good for getting rid of content that nobody needs anymore.
     *
     * @param urls The complete URLs, including all parameters that got added with {@link WebRequest#query(String, Object)}, in the same order. Otherwise, their content gets deleted too.
     */
    public void retainOnly(@NotNull Collection<String> urls) {
        Set<Path> usedFiles = new HashSet<>();
        for (String url : urls) {
            usedFiles.add(this.getFile(url));
        }
        this.deleteFiles(usedFiles);
    }

    private void deleteFiles(@NotNull Set<Path> except) {
        try {
            for (CachedFile cachedFile : this.listFiles()) {
                if (!except.contains(cachedFile.path())) FileUtils.deleteQuietly(cachedFile.path());
            }
        } catch (IOException ex) {
            LOGGER.warn("[PERSEPHONE] Failed to clean up the web cache: {}", this.directory, ex);
        }
        this.estimatedBytes.set(-1L);
    }

    private void limitSize(long addedBytes) throws IOException {
        long estimation = this.estimatedBytes.get();
        // Replaced files count twice here, which only means that it takes a closer look a bit too early
        if ((estimation >= 0L) && (this.estimatedBytes.addAndGet(addedBytes) <= this.maxBytes)) return;
        List<CachedFile> files = this.listFiles();
        files.sort(Comparator.comparing(CachedFile::lastModified));
        long size = files.stream().mapToLong(CachedFile::size).sum();
        for (CachedFile file : files) {
            if (size <= this.maxBytes) break;
            if (FileUtils.deleteQuietly(file.path())) size -= file.size();
        }
        this.estimatedBytes.set(size);
    }

    @NotNull
    private List<CachedFile> listFiles() throws IOException {
        List<CachedFile> files = new ArrayList<>();
        if (!Files.isDirectory(this.directory)) return files;
        Instant oldestTempFile = Instant.now().minus(MAX_TEMP_FILE_AGE);
        try (DirectoryStream<Path> paths = Files.newDirectoryStream(this.directory, path -> PathUtils.hasExtension(path, FILE_EXTENSION) || PathUtils.hasExtension(path, "tmp"))) {
            for (Path path : paths) {
                try {
                    BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class);
                    if (PathUtils.hasExtension(path, FILE_EXTENSION)) {
                        files.add(new CachedFile(path, attributes.size(), attributes.lastModifiedTime()));
                    } else if (attributes.lastModifiedTime().toInstant().isBefore(oldestTempFile)) {
                        FileUtils.deleteQuietly(path);
                    }
                } catch (NoSuchFileException ignored) {
                    // Another thread deleted it
                }
            }
        }
        return files;
    }

    // ---------------------------------------- Files ----------------------------------------

    /**
     * @param url Different ways to write the same URL lead to the same file.
     */
    @NotNull
    private Path getFile(@NotNull String url) {
        URI parsed = WebUrls.parse(url);
        String name = (parsed != null) ? UrlBuilder.of(parsed).fragment(null).toString() : url;
        return this.directory.resolve(HashAlgorithm.SHA_256.hashText(name) + "." + FILE_EXTENSION);
    }

    private static boolean isNewerThan(@NotNull Path file, @NotNull Duration maxAge) {
        if (maxAge.isZero()) return false;
        try {
            Duration age = Duration.between(Files.getLastModifiedTime(file).toInstant(), Instant.now());
            // If the clock of the system got changed, the file can come from the future, and would never get old
            return !age.isNegative() && (age.compareTo(maxAge) < 0);
        } catch (IOException ex) {
            // Another thread could have deleted it
            return false;
        }
    }

    /**
     * Remembers that the server just said that the content still is up to date.
     */
    private void confirm(@NotNull String url) {
        Path file = this.getFile(url);
        try {
            Files.setLastModifiedTime(file, FileTime.from(Instant.now()));
        } catch (IOException ex) {
            LOGGER.debug("[PERSEPHONE] Failed to update file in the web cache: {}", file, ex);
        }
    }

    private record CachedFile(@NotNull Path path, long size, @NotNull FileTime lastModified) {
    }

}
