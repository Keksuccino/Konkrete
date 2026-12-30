package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.container.ArrayByteSource;
import de.keksuccino.persephone.media.video.container.ByteSource;
import de.keksuccino.persephone.media.video.container.FileByteSource;
import de.keksuccino.persephone.threading.DaemonThreads;
import de.keksuccino.persephone.web.WebLimits;
import de.keksuccino.persephone.web.WebUrls;
import de.keksuccino.persephone.web.WebUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.IoSupplier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/**
 * Subtitles that come in a separate file next to the video, for {@link VideoPlayer#setSubtitleFile(SubtitleFile)}: SRT, ASS, SSA, VTT (WebVTT) or SUP (PGS). The content of the file counts, not its
 * name. Text can have any common encoding.<br>
 * Nothing gets opened or downloaded before a player needs it. So nothing gets thrown here if the file is missing or broken, see {@link VideoPlayer#getSubtitleProblem()}.<br>
 * The same object can get used by several players and as often as needed. Everything that doesn't come from {@link #ofFile(Path)} gets loaded only once and then stays in the memory for as long as the
 * object exists. So don't keep objects that nobody needs anymore. They don't have to get closed.
 */
public final class SubtitleFile {

    /** Way more than normal subtitles need. The largest ones consist of images and have about 100 MB for a long movie. */
    private static final int MAX_SIZE = 512 * 1024 * 1024;
    /** How often somebody who waits for the content checks if that's still needed. */
    private static final long CANCEL_CHECK_MILLIS = 50L;

    private final String name;
    /** NULL if everything has to get loaded into the memory. */
    @Nullable
    private final Path file;
    @Nullable
    private final IoSupplier<InputStream> stream;

    // Guarded by this object
    /** Everything that isn't a normal file only gets loaded once. */
    private byte @Nullable [] data;
    private boolean loading;
    /** Why loading it the last time failed. */
    @Nullable
    private IOException problem;

    private SubtitleFile(@NotNull String name, @Nullable Path file, @Nullable IoSupplier<InputStream> stream, byte @Nullable [] data) {
        this.name = Objects.requireNonNull(name);
        this.file = file;
        this.stream = stream;
        this.data = data;
    }

    @NotNull
    public static SubtitleFile ofFile(@NotNull Path file) {
        return new SubtitleFile(file.toString(), file, null, null);
    }

    /**
     * A file from a mod or resource pack, like {@code mymod:videos/intro.ass}.
     */
    @NotNull
    public static SubtitleFile ofResource(@NotNull Identifier location) {
        Objects.requireNonNull(location);
        return ofStream(() -> Minecraft.getInstance().getResourceManager().open(location), location.toString());
    }

    /**
     * A file from the internet with the limits of {@link WebLimits#GENERAL}.
     */
    @NotNull
    public static SubtitleFile ofUrl(@NotNull String url) {
        return ofUrl(url, WebLimits.GENERAL);
    }

    @NotNull
    public static SubtitleFile ofUrl(@NotNull String url, @NotNull WebLimits limits) {
        Objects.requireNonNull(url);
        Objects.requireNonNull(limits);
        return ofStream(() -> WebUtils.openStream(url, limits), WebUrls.hideSecrets(url));
    }

    /**
     * @param opener Gets called in the background, so it can take a while. Only gets called again if it failed before. Its stream gets read completely and then closed.
     * @param name Only for log messages.
     */
    @NotNull
    public static SubtitleFile ofStream(@NotNull IoSupplier<InputStream> opener, @NotNull String name) {
        return new SubtitleFile(name, null, Objects.requireNonNull(opener), null);
    }

    /**
     * @param data The content of the file. Doesn't get copied, so it must not change anymore.
     * @param name Only for log messages.
     */
    @NotNull
    public static SubtitleFile ofBytes(byte @NotNull [] data, @NotNull String name) {
        return new SubtitleFile(name, null, null, Objects.requireNonNull(data));
    }

    @NotNull
    public String getName() {
        return this.name;
    }

    /**
     * Can take long if it has to get downloaded first.
     *
     * @param cancelled Stops waiting for the download with a {@link PacketReader.CancelledException} soon after this returns true. The download itself goes on, so the next call can use it.
     */
    @NotNull
    ByteSource open(@NotNull BooleanSupplier cancelled) throws IOException {
        return (this.file != null) ? new FileByteSource(this.file) : new ArrayByteSource(this.awaitData(cancelled));
    }

    private synchronized byte @NotNull [] awaitData(@NotNull BooleanSupplier cancelled) throws IOException {
        if ((this.data == null) && !this.loading) {
            this.loading = true;
            this.problem = null;
            DaemonThreads.start("Persephone-SubtitleLoader", this::load);
        }
        while (this.loading) {
            if (cancelled.getAsBoolean()) throw new PacketReader.CancelledException("Waiting for subtitles got cancelled");
            try {
                this.wait(CANCEL_CHECK_MILLIS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new PacketReader.CancelledException("Waiting for subtitles got interrupted");
            }
        }
        if (this.data == null) throw this.problem;
        return this.data;
    }

    private void load() {
        byte[] data = null;
        IOException problem = null;
        try (InputStream in = this.stream.get()) {
            data = in.readNBytes(MAX_SIZE);
            if ((data.length == MAX_SIZE) && (in.read() >= 0)) throw new IOException("The subtitles are too large");
        } catch (IOException ex) {
            problem = ex;
        } catch (Throwable ex) {
            // No matter what went wrong, nobody must wait forever
            problem = new IOException("Failed to load subtitles", ex);
        }
        synchronized (this) {
            this.data = (problem == null) ? data : null;
            this.problem = problem;
            this.loading = false;
            this.notifyAll();
        }
    }

    @Override
    public String toString() {
        return this.name;
    }

}
