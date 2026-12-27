package de.keksuccino.persephone.web;

import de.keksuccino.persephone.file.FileConflictStrategy;
import de.keksuccino.persephone.file.FileTaskProgress;
import de.keksuccino.persephone.threading.BackgroundTask;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CancellationException;

/**
 * Downloads a file to the drive.
 *
 * <pre>{@code
 * WebDownload.of(url).to(file).checksum(Checksum.of(hash)).progress(progress).runAsync();
 * }</pre>
 *
 * <ul>
 *     <li>The target file only appears when the download is complete and has the right checksum. Until then, the data goes to a hidden file next to it.</li>
 *     <li>If the connection breaks, the download continues where it stopped, if the server supports that.</li>
 *     <li>By default, there is no limit for the size and the overall time. Set one with {@link WebRequest#limits(WebLimits)} for URLs that aren't trusted.</li>
 * </ul>
 */
public final class WebDownload {

    final WebRequest request;
    final List<String> urls = new ArrayList<>();
    @Nullable
    Path targetFile;
    @Nullable
    Path targetDirectory;
    FileConflictStrategy conflicts = FileConflictStrategy.OVERWRITE;
    @Nullable
    Checksum checksum;
    @Nullable
    String checksumUrl;
    boolean keepsPartialFile = false;
    boolean onlyIfNewer = false;
    @Nullable
    StartListener startListener;
    @Nullable
    FileTaskProgress progress;

    private WebDownload(@NotNull WebRequest request) {
        this.request = request;
        this.urls.add(request.getUrl());
        this.progress = request.progress;
    }

    @NotNull
    public static WebDownload of(@NotNull String url) {
        return of(WebRequest.get(url).limits(WebLimits.DOWNLOAD));
    }

    /**
     * For downloads that need more options, like a login. Remember to set {@link WebLimits#DOWNLOAD} or other limits, because the normal ones are too low for big files.
     * Downloads use {@link WebRetry#DOWNLOAD} if the request has no other setting for that.
     */
    @NotNull
    public static WebDownload of(@NotNull WebRequest request) {
        return new WebDownload(request.copy());
    }

    // ---------------------------------------- Options ----------------------------------------

    /**
     * @param file The path of the file itself. Missing directories get created. If it is a link, the file it leads to gets replaced.
     */
    @NotNull
    public WebDownload to(@NotNull Path file) {
        this.targetFile = Objects.requireNonNull(file);
        this.targetDirectory = null;
        return this;
    }

    /**
     * Uses the name that the server tells, or the one from the URL. It always is a valid file name and never leads out of the directory, but it can have any extension.
     * Use {@link #onStart(StartListener)} to reject files that shouldn't end up there.
     */
    @NotNull
    public WebDownload intoDirectory(@NotNull Path directory) {
        this.targetDirectory = Objects.requireNonNull(directory);
        this.targetFile = null;
        return this;
    }

    /**
     * What to do if the target file exists already. By default, it gets replaced.
     */
    @NotNull
    public WebDownload onConflict(@NotNull FileConflictStrategy conflicts) {
        this.conflicts = Objects.requireNonNull(conflicts);
        return this;
    }

    /**
     * Makes sure that the file is the right one. If the target file has this checksum already, nothing gets downloaded.
     */
    @NotNull
    public WebDownload checksum(@NotNull Checksum checksum) {
        this.checksum = Objects.requireNonNull(checksum);
        this.checksumUrl = null;
        return this;
    }

    /**
     * Like {@link #checksum(Checksum)}, but gets it from a checksum file on a server.
     *
     * @param url The URL of the checksum file, which often is the URL of the download with {@code .sha256} at its end.
     */
    @NotNull
    public WebDownload checksumFrom(@NotNull String url) {
        this.checksumUrl = Objects.requireNonNull(url);
        this.checksum = null;
        return this;
    }

    /**
     * Adds URLs that get used one after another if the download fails. The logins of the request only get sent to the server of the first URL, and its query parameters only to the first URL itself.
     */
    @NotNull
    public WebDownload mirrors(@NotNull String... urls) {
        this.urls.addAll(List.of(urls));
        return this;
    }

    /**
     * If the download fails or the game closes, keeps what is there already, so running the same download again only loads the rest. Good for big files.
     * Incomplete files that didn't get continued for two weeks get deleted by the next download into the same directory.
     */
    @NotNull
    public WebDownload resumable() {
        this.keepsPartialFile = true;
        return this;
    }

    /**
     * Only downloads the file if it is newer than the existing target file, if the server supports that. Only works well for files that always got downloaded with this option,
     * because it also gives them the modification time they have on the server.
     */
    @NotNull
    public WebDownload onlyIfNewer() {
        this.onlyIfNewer = true;
        return this;
    }

    /**
     * @param listener Gets called right before the file gets written to the drive, and can still reject it.
     */
    @NotNull
    public WebDownload onStart(@NotNull StartListener listener) {
        this.startListener = Objects.requireNonNull(listener);
        return this;
    }

    /**
     * @param progress Counts the downloaded bytes, and can cancel the download.
     */
    @NotNull
    public WebDownload progress(@NotNull FileTaskProgress progress) {
        this.progress = Objects.requireNonNull(progress);
        return this;
    }

    // ---------------------------------------- Running ----------------------------------------

    /**
     * Like {@link #run()}, but runs in the background. Cancelling the returned task stops the download.
     */
    @NotNull
    public BackgroundTask<Result> runAsync() {
        return BackgroundTask.start("Persephone-WebDownload", this::run);
    }

    /**
     * Downloads the file and waits until it is complete.
     *
     * @throws IOException If the download failed with all URLs. The target file didn't change then.
     * @throws CancellationException If the progress got cancelled.
     */
    @NotNull
    public Result run() throws IOException {
        if ((this.targetFile == null) && (this.targetDirectory == null)) throw new IllegalStateException("The download has no target");
        return new DownloadRun(this).run();
    }

    /**
     * @param file Where the file is now.
     * @param downloaded FALSE if nothing had to get downloaded, because the right file was there already.
     */
    public record Result(@NotNull Path file, boolean downloaded) {
    }

    @FunctionalInterface
    public interface StartListener {

        /**
         * Runs in the thread of the download. Only gets called again if a mirror leads to another target.
         *
         * @param info What the server told about the file.
         * @param target Where the file is going to end up. It can still get another name if there is a file already and {@link #onConflict(FileConflictStrategy)} says to keep both.
         * @throws IOException To reject the file. Stops the whole download without trying other mirrors.
         */
        void onStart(@NotNull RemoteFileInfo info, @NotNull Path target) throws IOException;

    }

}
