package de.keksuccino.persephone.web;

import de.keksuccino.persephone.file.FileConflictStrategy;
import de.keksuccino.persephone.file.FileUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpTimeoutException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One single run of a {@link WebDownload}, including all mirrors and retries.
 *
 * <p>If the connection breaks, the next request only asks for the missing part of the file. The parts only fit together if they belong to the same version of the file, so that gets checked
 * every time, see {@link PartialFile}. Every other surprise just means that the download starts again from the beginning.</p>
 */
final class DownloadRun {

    private static final Logger LOGGER = LogManager.getLogger();

    private static final int BUFFER_SIZE = 64 * 1024;
    /** If at least this much arrived before the connection broke, it doesn't count as failed try, because the download gets further every time. */
    private static final long MIN_PROGRESS_BYTES = 1024L * 1024L;
    /** Like {@code bytes 100-199/200}. */
    private static final Pattern CONTENT_RANGE = Pattern.compile("(?i)bytes\\s+(\\d+)-\\d+/(\\d+|\\*)");

    private final WebDownload options;
    private final WebOperation operation;
    private final WebRetry retry;
    /** The last target the listener knows about. */
    @Nullable
    private Path announcedTarget;
    @Nullable
    private IOException rejection;
    /** If the current URL already sent a part of the file, so it generally works. */
    private boolean receivedData;
    /** If the current partial file has data that an earlier run downloaded. */
    private boolean continuesOldFile;

    DownloadRun(@NotNull WebDownload options) {
        this.options = options;
        this.operation = new WebOperation(options.request.limits.overallTimeout(), options.progress);
        this.retry = options.request.getRetry(WebRetry.DOWNLOAD);
    }

    @NotNull
    WebDownload.Result run() throws IOException {
        this.operation.requireActive();
        Path targetFile = this.options.targetFile;
        if ((targetFile != null) && Files.exists(targetFile, LinkOption.NOFOLLOW_LINKS)) {
            if (this.options.conflicts == FileConflictStrategy.SKIP) return new WebDownload.Result(targetFile, false);
            // Replacing a directory with a file never works, so there is no need to download the file first to find that out
            if ((this.options.conflicts == FileConflictStrategy.FAIL) || ((this.options.conflicts == FileConflictStrategy.OVERWRITE) && Files.isDirectory(targetFile))) throw new FileAlreadyExistsException(targetFile.toString());
        }
        Checksum checksum = this.loadChecksum();
        if ((checksum != null) && (targetFile != null) && Files.isRegularFile(targetFile) && checksum.matches(targetFile, this.operation)) return new WebDownload.Result(targetFile, false);
        IOException firstFailure = null;
        for (String url : this.options.urls) {
            try {
                WebDownload.Result result = this.runWith(url, checksum);
                if (this.options.keepsPartialFile) this.deleteLeftovers(url);
                return result;
            } catch (IOException ex) {
                if (!this.canUseMirror(ex)) throw ex;
                if (firstFailure == null) {
                    firstFailure = ex;
                } else {
                    firstFailure.addSuppressed(ex);
                }
                if (!url.equals(this.options.urls.getLast())) LOGGER.warn("[PERSEPHONE] Download failed, trying the next mirror: {}", WebUrls.hideSecrets(url), ex);
            }
        }
        throw Objects.requireNonNull(firstFailure);
    }

    /**
     * @return FALSE if the download got stopped on purpose, or if another server wouldn't change anything.
     */
    private boolean canUseMirror(@NotNull IOException failure) {
        if (Thread.currentThread().isInterrupted() || WebFailures.isStopped(failure) || WebFailures.isOverallTimeout(failure)) return false;
        return (failure != this.rejection) && !(failure instanceof LocalFailure) && !(failure instanceof FileSystemException);
    }

    @Nullable
    private Checksum loadChecksum() throws IOException {
        if (this.options.checksumUrl == null) return this.options.checksum;
        URI url = WebUrls.parse(this.options.urls.getFirst());
        String fileName = (url != null) ? WebUrls.getFileName(url) : null;
        WebRequest request = this.options.request.copyForUrl(this.options.checksumUrl).limits(WebLimits.TEXT);
        request.operation = this.operation;
        return Checksum.parse(request.fetch(WebResponse::readText), Objects.requireNonNullElse(fileName, ""));
    }

    /**
     * @param usedUrl The one that worked. Nothing is left of it.
     */
    private void deleteLeftovers(@NotNull String usedUrl) throws IOException {
        for (String url : this.options.urls) {
            if (!url.equals(usedUrl)) PartialFile.deleteLeftovers(this.getDirectory(), this.getCompleteUrl(url));
        }
    }

    /**
     * @return The directory of the target file, which also is the one for the incomplete file, because only moving files on the same drive is instant.
     */
    @NotNull
    private Path getDirectory() throws IOException {
        if (this.options.targetDirectory != null) return this.options.targetDirectory;
        return Objects.requireNonNull(resolveLink(Objects.requireNonNull(this.options.targetFile)).toAbsolutePath().getParent());
    }

    /**
     * @return The URL with all query parameters, so different files never share the same partial file.
     */
    @NotNull
    private String getCompleteUrl(@NotNull String url) {
        try {
            return this.options.request.copyForUrl(url).buildUrl().toString();
        } catch (IOException ex) {
            // The request fails with the same exception, and nothing gets written then
            return url;
        }
    }

    // ---------------------------------------- Retrying ----------------------------------------

    @NotNull
    private WebDownload.Result runWith(@NotNull String url, @Nullable Checksum checksum) throws IOException {
        Path directory = FileUtils.createDirectory(this.getDirectory());
        try (PartialFile partialFile = PartialFile.open(directory, this.getCompleteUrl(url), this.options.keepsPartialFile)) {
            int failedTries = 0;
            long bestSize = partialFile.getSize();
            this.receivedData = false;
            this.continuesOldFile = bestSize > 0L;
            while (true) {
                try {
                    WebDownload.Result result = this.tryDownload(url, directory, partialFile, checksum);
                    if (result != null) return result;
                    this.operation.requireActive();
                } catch (IOException ex) {
                    if (!this.canTryAgain(ex)) throw ex;
                    // Compares with the best try so far, because servers that can't continue downloads always start from the beginning, and could do that forever
                    long size = partialFile.getSize();
                    failedTries = ((size - bestSize) >= MIN_PROGRESS_BYTES) ? 0 : (failedTries + 1);
                    bestSize = Math.max(bestSize, size);
                    Duration delay = this.retry.getDelay(Math.max(0, failedTries - 1), (ex instanceof WebStatusException statusFailure) ? statusFailure.getRetryDelay() : null);
                    if ((delay == null) || !this.operation.allowsDelay(delay)) throw ex;
                    LOGGER.debug("[PERSEPHONE] A download failed, trying to continue in {} ms: {}", delay.toMillis(), WebUrls.hideSecrets(url), ex);
                    this.operation.sleep(delay);
                }
            }
        }
    }

    private boolean canTryAgain(@NotNull IOException failure) {
        if (!this.canUseMirror(failure)) return false;
        if (failure instanceof WebStatusException statusFailure) return statusFailure.isTemporary();
        // If this server never worked so far, waiting for it again would most likely only make everything take longer. If it did, the internet connection could be gone for a moment.
        if ((failure instanceof HttpTimeoutException) || WebFailures.isUnreachable(failure)) return this.receivedData;
        return WebFailures.isTemporary(failure);
    }

    // ---------------------------------------- Downloading ----------------------------------------

    /**
     * @return NULL if nothing went wrong but there has to be another request right away, because the server only sent a part of the file or because the existing data wasn't usable.
     */
    @Nullable
    private WebDownload.Result tryDownload(@NotNull String url, @NotNull Path directory, @NotNull PartialFile partialFile, @Nullable Checksum checksum) throws IOException {
        // Always asks for the last existing byte again. If the file was complete already, there would be nothing left to ask for, which servers answer with an error.
        long start = Math.max(0L, partialFile.getSize() - 1L);
        WebRequest request = this.options.request.copyForUrl(url).retry(WebRetry.NONE);
        request.operation = this.operation;
        // The size of compressed answers isn't known, and they can't get continued
        request.allowsCompression = false;
        Path targetFile = this.options.targetFile;
        if (start > 0L) {
            request.header("Range", "bytes=" + start + "-");
        } else if (this.options.onlyIfNewer && (targetFile != null) && Files.isRegularFile(targetFile)) {
            request.header("If-Modified-Since", HeaderText.formatDate(Files.getLastModifiedTime(targetFile).toInstant()));
        }
        try (WebResponse response = request.send()) {
            int status = response.getStatusCode();
            if ((status == 304) && (targetFile != null)) return new WebDownload.Result(targetFile, false);
            boolean continues = (start > 0L) && (status == 206) && (start == getRangeStart(response)) && partialFile.belongsTo(getVersion(response));
            if ((start > 0L) && !continues && ((status == 206) || isRangeProblem(status))) {
                // The existing data is useless, for example because the file on the server is smaller now
                partialFile.delete();
                return null;
            }
            response.requireSuccess();
            Path target = (targetFile != null) ? resolveLink(targetFile) : directory.resolve(response.getFileName());
            if (this.shouldSkip(response, target)) return new WebDownload.Result(target, false);
            this.announce(response, target);
            if (!continues) {
                start = 0L;
                this.continuesOldFile = false;
                partialFile.restart(getVersion(response));
            }
            if (!this.receive(response, directory, partialFile, start)) return null;
            return this.complete(response, target, partialFile, checksum);
        }
    }

    /**
     * @return If the status means that the server doesn't like the range. Others, like a wrong login, say nothing about the existing data.
     */
    private static boolean isRangeProblem(int status) {
        return (status == 400) || (status == 412) || (status == 416) || (status == 501);
    }

    /**
     * If the server decides the name, this is the first moment to find out if there is such a file already.
     */
    private boolean shouldSkip(@NotNull WebResponse response, @NotNull Path target) throws IOException {
        if ((this.options.targetFile != null) || !Files.exists(target, LinkOption.NOFOLLOW_LINKS)) return false;
        if (this.options.conflicts == FileConflictStrategy.SKIP) return true;
        if (this.options.conflicts == FileConflictStrategy.FAIL) throw new FileAlreadyExistsException(target.toString());
        Instant lastModified = response.getLastModified();
        return this.options.onlyIfNewer && (lastModified != null) && Files.isRegularFile(target) && !lastModified.isAfter(Files.getLastModifiedTime(target).toInstant());
    }

    private void announce(@NotNull WebResponse response, @NotNull Path target) throws IOException {
        if ((this.options.startListener == null) || target.equals(this.announcedTarget)) return;
        this.announcedTarget = target;
        try {
            this.options.startListener.onStart(RemoteFileInfo.of(response), target);
        } catch (IOException ex) {
            this.rejection = ex;
            throw ex;
        }
    }

    /**
     * @param start Where the data of the response belongs in the file.
     * @return FALSE if this only was a part of the file.
     */
    private boolean receive(@NotNull WebResponse response, @NotNull Path directory, @NotNull PartialFile partialFile, long start) throws IOException {
        long size = response.getSize();
        long totalSize = getTotalSize(response);
        long maxBytes = this.options.request.limits.maxBytes();
        if (totalSize > maxBytes) throw new WebSizeLimitException(response.getUrl(), maxBytes);
        if (size > FileUtils.getUsableSpace(directory)) throw new LocalFailure("There is not enough space for a file with " + FileUtils.formatSize(start + size) + " in: " + directory);
        this.operation.getCounter().setTotal(totalSize);
        this.operation.getCounter().setPosition(start);
        InputStream in = response.openStream();
        long position = start;
        byte[] buffer = new byte[BUFFER_SIZE];
        try (PartialFile.Writer writer = partialFile.openWriter(start)) {
            int read;
            // The server only sends small pieces, so this collects them to write less often
            while ((read = readPieces(in, buffer)) > 0) {
                this.operation.requireActive();
                try {
                    writer.write(buffer, read);
                } catch (IOException ex) {
                    throw new LocalFailure("Failed to write the download to: " + directory, ex);
                }
                this.receivedData = true;
                position += read;
                // The limit of the response doesn't know about the data that was there already
                if (position > maxBytes) throw new WebSizeLimitException(response.getUrl(), maxBytes);
                this.operation.getCounter().setPosition(position);
            }
            writer.flushToDrive();
        }
        if ((totalSize < 0L) || (position == totalSize)) return true;
        // Servers can send less than they got asked for, but then they have to send at least something new that can get continued. Otherwise, this would never end.
        boolean canContinue = (position < totalSize) && (position > (start + 1L)) && (partialFile.getSize() == position);
        if (!canContinue) throw WebFailures.createIncompleteException(WebUrls.hideSecrets(response.getUrl()));
        return false;
    }

    /**
     * Fills the buffer as far as possible without waiting for the server. If the server stops sending data, this returns what is there already, so it doesn't get lost.
     *
     * @return The number of bytes, or -1 if there are no more.
     */
    private static int readPieces(@NotNull InputStream in, byte @NotNull [] buffer) throws IOException {
        int length = in.read(buffer);
        while ((length > 0) && (length < buffer.length) && (in.available() > 0)) {
            int read = in.read(buffer, length, buffer.length - length);
            if (read <= 0) break;
            length += read;
        }
        return length;
    }

    @Nullable
    private WebDownload.Result complete(@NotNull WebResponse response, @NotNull Path target, @NotNull PartialFile partialFile, @Nullable Checksum checksum) throws IOException {
        if ((checksum != null) && !checksum.matches(partialFile.getFile(), this.operation)) {
            partialFile.delete();
            // The old data could have been broken, so it deserves another chance without it
            if (this.continuesOldFile) return null;
            throw new IOException("The downloaded file is broken or not the expected one, because it has the wrong checksum: " + WebUrls.hideSecrets(response.getUrl()));
        }
        Instant lastModified = this.options.onlyIfNewer ? response.getLastModified() : null;
        if (lastModified != null) Files.setLastModifiedTime(partialFile.getFile(), FileTime.from(lastModified));
        this.operation.requireActive();
        Path file = FileUtils.move(partialFile.getFile(), target, this.options.conflicts, null, null);
        // Something else could have created the target file in the meantime, so moving can still skip it
        boolean skipped = Files.exists(partialFile.getFile());
        partialFile.delete();
        return new WebDownload.Result(file, !skipped);
    }

    /**
     * If the target is a link, the file it leads to gets replaced, not the link. Only for targets that the caller chose, because names of servers must never lead out of the directory.
     */
    @NotNull
    private static Path resolveLink(@NotNull Path file) throws IOException {
        return (Files.isSymbolicLink(file) && Files.exists(file)) ? file.toRealPath() : file;
    }

    // ---------------------------------------- Headers ----------------------------------------

    /**
     * @return Something that changes every time the file on the server changes, or NULL if the server tells nothing like that.
     */
    @Nullable
    private static String getVersion(@NotNull WebResponse response) {
        String etag = response.getHeader("ETag");
        // Weak ones start with "W/" and also stay the same if only small details change, but parts have to fit together exactly
        String version = ((etag != null) && !etag.startsWith("W/")) ? etag : response.getHeader("Last-Modified");
        // Positions in unpacked data say nothing about positions in the packed data that the server sends
        return ((version != null) && !response.isPacked()) ? (version + " " + getTotalSize(response)) : null;
    }

    /**
     * @return The size of the complete file, or -1 if the server didn't tell it.
     */
    private static long getTotalSize(@NotNull WebResponse response) {
        Matcher range = matchRange(response);
        return (range != null) ? parseNumber(range.group(2)) : response.getSize();
    }

    /**
     * @return -1 if the answer has no range.
     */
    private static long getRangeStart(@NotNull WebResponse response) {
        Matcher range = matchRange(response);
        return (range != null) ? parseNumber(range.group(1)) : -1L;
    }

    @Nullable
    private static Matcher matchRange(@NotNull WebResponse response) {
        String header = (response.getStatusCode() == 206) ? response.getHeader("Content-Range") : null;
        Matcher matcher = (header != null) ? CONTENT_RANGE.matcher(header.strip()) : null;
        return ((matcher != null) && matcher.matches()) ? matcher : null;
    }

    private static long parseNumber(@NotNull String text) {
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException ex) {
            return -1L;
        }
    }

    /**
     * Something on this computer went wrong, so other servers wouldn't help.
     */
    private static final class LocalFailure extends IOException {

        private LocalFailure(@NotNull String message) {
            super(message);
        }

        private LocalFailure(@NotNull String message, @NotNull IOException cause) {
            super(message, cause);
        }

    }

}
