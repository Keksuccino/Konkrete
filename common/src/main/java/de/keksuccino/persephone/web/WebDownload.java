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
 * Downloads a file from the web to the drive. For content that is only needed in the memory, use a {@link WebRequest}, or a {@link WebCache} if it is needed again and again.
 *
 * <pre>{@code
 * WebDownload.of(url).to(file).checksum(Checksum.of(hash)).runAsync().whenCompleteAsync((result, failure) -> {
 *     if (failure != null) {
 *         LOGGER.error("Failed to download the file", failure);
 *     } else {
 *         this.useFile(result.file());
 *     }
 * }, ClientExecutor.INSTANCE);
 * }</pre>
 *
 * <ul>
 *     <li>Every download needs a target, so either {@link #to(Path)} or {@link #intoDirectory(Path)}.</li>
 *     <li>{@link #runAsync()} downloads in the background, {@link #run()} blocks until the file is there. Neither of them logs failures, so always handle them.</li>
 *     <li>The target file only appears when the download is complete and has the right checksum. Until then, the data goes to a hidden file next to it.</li>
 *     <li>If the connection breaks, the download continues where it stopped, if the server supports that.</li>
 *     <li>By default, there is no limit for the size and the overall time. <b>URLs that come from other players, servers or downloaded content need more protection</b>: use {@link #of(WebRequest)}
 *     for them, with {@link WebRequest#blockLocalAddresses()} and fitting {@link WebRequest#limits(WebLimits)}. Otherwise, they could reach other devices of the user or fill the drive.</li>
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

    /**
     * Creates a download, but doesn't start it yet. There is no limit for the size and the overall time, see {@link WebLimits#DOWNLOAD}. For URLs that aren't trusted, use {@link #of(WebRequest)}
     * with own limits and {@link WebRequest#blockLocalAddresses()}.
     */
    @NotNull
    public static WebDownload of(@NotNull String url) {
        return of(WebRequest.get(url).limits(WebLimits.DOWNLOAD));
    }

    /**
     * Creates a download that needs more options, like a login, but doesn't start it yet. Remember to set {@link WebLimits#DOWNLOAD} or other limits, because the normal ones are too low for big
     * files. Downloads use {@link WebRetry#DOWNLOAD} if the request has no other setting for that.
     *
     * @param request Gets copied, so changing it later has no effect. Only {@code GET} works for downloads, so another method and the body of the request get ignored.
     */
    @NotNull
    public static WebDownload of(@NotNull WebRequest request) {
        return new WebDownload(request.copy());
    }

    // ---------------------------------------- Options ----------------------------------------

    /**
     * Sets the target file. Use {@link #intoDirectory(Path)} if the server should decide the name.
     *
     * @param file The path of the file itself. Missing directories get created. If it is a link, the file it leads to gets replaced.
     */
    @NotNull
    public WebDownload to(@NotNull Path file) {
        this.targetFile = Objects.requireNonNull(file);
        this.targetDirectory = null;
        return this;
    }

    /**
     * Downloads into this directory, with the name that the server tells, or the one from the URL. It always is a valid file name and never leads out of the directory, but it can have any
     * extension.
     *
     * <p><b>By default, this replaces a file with the same name, and the server decides which one that is.</b> So only use a directory that is made for these downloads, and never one with files of
     * the user, like {@code mods} or {@code config}. {@link #onConflict(FileConflictStrategy)} with {@link FileConflictStrategy#RENAME} keeps both files, and {@link #onStart(StartListener)} can
     * reject files that shouldn't end up there.</p>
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
     * Makes sure that the file is the right one. If the downloaded file has another checksum, it gets deleted, and the next one of the {@link #mirrors(String...)} gets tried. The download fails if
     * there is none left, and an existing target file stays the way it is.
     *
     * <p>If the file of {@link #to(Path)} has this checksum already, nothing gets downloaded.</p>
     */
    @NotNull
    public WebDownload checksum(@NotNull Checksum checksum) {
        this.checksum = Objects.requireNonNull(checksum);
        this.checksumUrl = null;
        return this;
    }

    /**
     * Makes sure that the file is the right one, like {@link #checksum(Checksum)}, but gets the checksum from a file on a server first. If that isn't possible, the download fails, also if there are
     * {@link #mirrors(String...)}.
     *
     * @param url The URL of the checksum file, which often is the URL of the download with {@code .sha256} at its end. It can have the hashes of multiple files. The download then uses the one with
     * the file name of its first URL.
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
     * If the download fails or the game closes, keeps what is there already, so running the same download again only loads the rest. Good for big files. Only works if the server tells the version of
     * the file with an {@code ETag} or {@code Last-Modified} header, because the parts of two versions don't fit together. Otherwise, the download starts from the beginning.
     * Incomplete files that didn't get continued for two weeks get deleted by the next download into the same directory.
     */
    @NotNull
    public WebDownload resumable() {
        this.keepsPartialFile = true;
        return this;
    }

    /**
     * Only downloads the file if it is newer than the existing target file, if the server supports that. Only works well for files that always got downloaded with this option, because it also gives
     * them the modification time they have on the server.
     */
    @NotNull
    public WebDownload onlyIfNewer() {
        this.onlyIfNewer = true;
        return this;
    }

    /**
     * Checks the file before its data gets written to the drive, for example to reject wrong types or extensions.
     *
     * <p>Only runs again for one of the {@link #mirrors(String...)} if the target is a different one. So with {@link #to(Path)}, the file of a mirror doesn't get checked if the listener already
     * accepted the one of an earlier URL. {@link #checksum(Checksum)} covers all of them.</p>
     *
     * @param listener Gets called in the thread of the download as soon as the server answered. Throws an exception to reject the file.
     */
    @NotNull
    public WebDownload onStart(@NotNull StartListener listener) {
        this.startListener = Objects.requireNonNull(listener);
        return this;
    }

    /**
     * Shows how far the download is, for example with a progress bar, and can stop it.
     *
     * @param progress Counts the downloaded bytes. Cancelling it stops the download, which then fails with a {@link CancellationException}.
     */
    @NotNull
    public WebDownload progress(@NotNull FileTaskProgress progress) {
        this.progress = Objects.requireNonNull(progress);
        return this;
    }

    // ---------------------------------------- Running ----------------------------------------

    /**
     * Downloads the file in the background. Never blocks, so it is safe in the main thread.
     *
     * <ul>
     *     <li>The result arrives in a background thread. Use methods like {@code thenAcceptAsync} with {@link de.keksuccino.persephone.threading.ClientExecutor#INSTANCE} to continue in the main
     *     thread.</li>
     *     <li><b>Nobody logs failures</b>, so always handle them, for example with {@code whenCompleteAsync}. The same things can go wrong as in {@link #run()}.</li>
     *     <li>Cancelling the returned task stops the download. That doesn't work with futures that got created from it, like the one that {@code thenAccept} returns.</li>
     *     <li>Don't change the options of the download while it runs.</li>
     * </ul>
     */
    @NotNull
    public BackgroundTask<Result> runAsync() {
        return BackgroundTask.start("Persephone-WebDownload", this::run);
    }

    /**
     * Downloads the file and blocks until it is complete. By default, that has no time limit, so never use this in the main thread. {@link #runAsync()} does the same in the background.
     *
     * @throws IOException If the download failed with all URLs. The target file didn't change then.
     * @throws CancellationException If the progress got cancelled.
     * @throws IllegalStateException If the download has no target.
     */
    @NotNull
    public Result run() throws IOException {
        if ((this.targetFile == null) && (this.targetDirectory == null)) throw new IllegalStateException("The download has no target");
        return new DownloadRun(this).run();
    }

    /**
     * @param file Where the file is now.
     * @param downloaded FALSE if the existing file stayed: because it has the right checksum already, because the server has no newer one (see {@link #onlyIfNewer()}), or because of
     * {@link FileConflictStrategy#SKIP}. In the last case, it can be any file, and not the one that should have been downloaded.
     */
    public record Result(@NotNull Path file, boolean downloaded) {
    }

    @FunctionalInterface
    public interface StartListener {

        /**
         * Runs in the thread of the download, before the first data gets written. Only gets called again if a mirror leads to another target.
         *
         * @param info What the server told about the file.
         * @param target Where the file is going to end up. It can still get another name if there is a file already and {@link #onConflict(FileConflictStrategy)} says to keep both.
         * @throws IOException To reject the file. Stops the whole download without trying other mirrors.
         */
        void onStart(@NotNull RemoteFileInfo info, @NotNull Path target) throws IOException;

    }

}
