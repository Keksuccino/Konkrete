package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.file.PersephoneDirectories;
import de.keksuccino.persephone.math.GeometryUtils;
import de.keksuccino.persephone.media.Playable;
import de.keksuccino.persephone.media.subtitle.SubtitleOptions;
import de.keksuccino.persephone.media.video.VideoCodec;
import de.keksuccino.persephone.media.video.VideoDecoders;
import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.container.AudioTrackInfo;
import de.keksuccino.persephone.media.video.container.ByteSource;
import de.keksuccino.persephone.media.video.container.Chapter;
import de.keksuccino.persephone.media.video.container.SubtitleTrackInfo;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import de.keksuccino.persephone.media.video.container.TrackType;
import de.keksuccino.persephone.media.video.container.VideoTrackInfo;
import de.keksuccino.persephone.media.video.decoder.DecodedPicture;
import de.keksuccino.persephone.media.video.player.loop.LoopMemory;
import de.keksuccino.persephone.platform.Services;
import de.keksuccino.persephone.rendering.GuiTextures;
import de.keksuccino.persephone.rendering.texture.RenderableTexture;
import de.keksuccino.persephone.threading.ClientExecutor;
import de.keksuccino.persephone.threading.DaemonThreads;
import de.keksuccino.persephone.web.WebLimits;
import de.keksuccino.persephone.web.WebUrls;
import de.keksuccino.persephone.web.WebUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.sounds.SoundSource;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.Closeable;
import java.io.InputStream;
import java.lang.ref.Cleaner;
import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.DoubleSupplier;

/**
 * Plays MP4, WebM and MKV videos with AV1, VP9 or VP8 pictures and sound like Opus, MP3 or FLAC, completely in Java and without any other mod or native library:
 *
 * <pre>{@code
 * // Store it in a field
 * VideoPlayer player = VideoPlayer.ofResource(Identifier.fromNamespaceAndPath("mymod", "videos/intro.webm"));
 * player.setLooping(true);
 * player.play();
 * // In every frame that shows the video
 * player.render(graphics, 0, 0, screen.width, screen.height, VideoScaling.COVER);
 * // When nobody needs it anymore
 * player.close();
 * }</pre>
 *
 * <p>The video gets loaded in the background right after creating the player, which then shows its first picture. {@link #play()} starts it. All methods can get called by any thread, at any time and in
 * any order, except where something else is written: calls while the video still loads get done as soon as it's loaded, and only the last one of many seeks counts. After closing the player or after an
 * error, starting the video or changing its position does nothing. Several players can play at the same time. All times are seconds.</p>
 *
 * <p>Three things are important for every player:</p>
 * <ul>
 *     <li><b>Call {@link #render(GuiGraphicsExtractor, float, float, float, float, VideoScaling) render} in every frame that shows the video</b>, also while there is no picture yet, because the
 *     player only prepares pictures while somebody asks for them. To show the video somewhere else than in the GUI, like in the world, call {@link #getTextureLocation()} in every frame instead and
 *     render that texture.</li>
 *     <li><b>Keep a reference to the player</b>, for example in a field. If nothing references it anymore, it gets garbage collected at some point, and the video just stops.</li>
 *     <li><b>{@link #close() Close} the player</b> when nobody needs it anymore, for example together with its screen. Otherwise, the video goes on with its sound, and its file and its threads stay
 *     open. When the game closes, all players get closed on their own.</li>
 * </ul>
 *
 * <p>A video that is missing, broken or not supported never throws an exception, because it gets loaded in the background. The player gets the state {@link VideoPlayerState#FAILED} instead and calls
 * {@link VideoPlayerListener#onFailed(VideoPlayer, Exception)}, and {@link #getErrorMessage()} has a text for the user. A player that failed can't play anymore, but still has to get closed. A new
 * attempt needs a new player.</p>
 *
 * <p>In frames that don't show the video, nothing has to get called. The video goes on, also its sound, loops and listeners, but after 2 seconds its pictures don't get decoded anymore. They are back
 * in sync shortly after the next call. A player that didn't play for 30 seconds frees its decoders and their memory, and starts them again when they are needed.</p>
 *
 * <h2>Languages and Subtitles</h2>
 * <p>{@link #getTracks(TrackType)} lists the audio and subtitle tracks of a video with their languages, as soon as the video is {@linkplain #isLoaded() loaded}. {@link #setAudioTrack(TrackInfo)} and
 * {@link #setSubtitleTrack(TrackInfo)} change them at any time, also while the video plays. {@link TrackNames} has names for them that people can choose from. Subtitles can also come from a separate
 * file. By default, the video plays its main audio track without subtitles.</p>
 *
 * <pre>{@code
 * player.setSubtitleFile(SubtitleFile.ofResource(Identifier.fromNamespaceAndPath("mymod", "videos/intro.ass")));
 * // As soon as isLoaded() is true, for example when a VideoPlayerListener hears that the state isn't LOADING anymore
 * for (TrackInfo track : player.getTracks(TrackType.AUDIO)) {
 *     if (track.isPlayable() && "de".equals(track.language())) player.setAudioTrack(track);
 * }
 * }</pre>
 *
 * <h2>Chapters</h2>
 * <p>{@link #getChapters()} lists the chapters of a video, and {@link #getChapter()} tells which one plays right now. {@link #seekToChapter(Chapter)}, {@link #seekToNextChapter()} and
 * {@link #seekToPreviousChapter()} jump to them. {@link ChapterNames} has their names in the language of the game. Videos without chapters can get some with {@link #setChapters(List)}:</p>
 *
 * <pre>{@code
 * player.setChapters(List.of(Chapter.of(0, "Intro"), Chapter.of(12.5, "The Village"), Chapter.of(80, "Credits")));
 * }</pre>
 *
 * <h2>Supported Videos</h2>
 * <ul>
 *     <li><b>File:</b> MP4, WebM and MKV. The content of the file counts, not its name. The codecs inside matter just as much: most MP4 files use H.264 and AAC, which are not supported.</li>
 *     <li><b>Video:</b> AV1, VP9 and VP8 with 8, 10 or 12 bits and all color formats, like 4:2:0 and 4:4:4. HDR gets converted to the colors of a normal screen. Not supported are other codecs like H.264 and
 *     H.265. Transparent videos play without their transparency.</li>
 *     <li><b>Audio:</b> Opus, Vorbis, MP3, FLAC, AC-3, E-AC-3 and PCM, which is sound without compression. Surround sound gets mixed to stereo. With other codecs, like AAC, the video plays without
 *     sound, see {@link #getAudioProblem()}.</li>
 *     <li><b>Subtitles:</b> ASS, SSA, SRT, WebVTT and PGS (the images of Blu-ray discs), as tracks in MKV files or in separate files. In MP4 files, WebVTT and Timed Text. Not supported are other formats
 *     like VobSub, closed captions and TTML.</li>
 *     <li><b>Size:</b> up to 8.9 million pixels, like 4096x2176, and up to 8192 pixels per side.</li>
 * </ul>
 *
 * <p><b>Stay below 4K if you can.</b> The CPU does all of the decoding, so 4K can be too much for slow computers. 1080p is the safest choice, 1440p is the highest recommended size. Lower
 * frame rates and bitrates help too. Videos with 10 bits need a bit more time per picture, and twice the memory.</p>
 *
 * <p><b>Short, calm loops need very little CPU time.</b> If a {@linkplain #setLooping(boolean) looping} video is short enough, it only gets decoded once, and plays from memory from the second round on. If the game can
 * use 2 GB of memory, that works for about 40 seconds in 720p if the camera stands still, 15 seconds if it moves slowly, and 5 seconds if everything moves. In 1080p, it's about half of that, and with 4 GB twice as much.
 * Longer videos get decoded in every round. A still camera, a smaller size and a shorter loop help the most, a lower bitrate hardly does.</p>
 */
public final class VideoPlayer implements Playable, RenderableTexture, Closeable {

    private static final Logger LOGGER = LogManager.getLogger();

    public static final double MIN_SPEED = 0.25D;
    public static final double MAX_SPEED = 2.0D;
    private static final double MICROS_PER_SECOND = 1_000_000.0D;

    /** Closes players that got forgotten, so at least their threads and files don't stay forever. */
    private static final Cleaner CLEANER = Cleaner.create();

    private final PlaybackEngine engine;
    private final VideoTexture texture;
    private final SoundVolume soundVolume;
    private final VideoSubtitles subtitles;
    private final List<VideoPlayerListener> listeners = new CopyOnWriteArrayList<>();
    private final Cleaner.Cleanable cleanable;
    private volatile boolean pausingWithGame;
    /** If somebody asked for the texture since the last frame. */
    private volatile boolean textureRequested;

    // -------- Opening --------

    /**
     * Plays a file from the drive. The file is open until the player gets closed or fails. If the file is missing or can't get played, nothing gets thrown here, see
     * {@link #getErrorMessage()} and {@link VideoPlayerListener#onFailed(VideoPlayer, Exception)}.
     */
    @NotNull
    public static VideoPlayer ofFile(@NotNull Path file) {
        return new VideoPlayer(new LocalSource(Objects.requireNonNull(file)), file.toString());
    }

    /**
     * Plays a video from a mod or resource pack, like {@code mymod:videos/intro.webm}. Works as soon as the game shows its loading screen, but not while mods get initialized, because
     * the resources aren't there yet. If the video is missing or can't get played, nothing gets thrown here, see {@link #getErrorMessage()} and
     * {@link VideoPlayerListener#onFailed(VideoPlayer, Exception)}.<br>
     * While the player is open, there is a temporary copy of the video on the drive, which needs as much space as the video itself.
     */
    @NotNull
    public static VideoPlayer ofResource(@NotNull Identifier location) {
        Objects.requireNonNull(location);
        // These videos are on the drive already, so they can't have any size like the ones from the internet. They would stop working for no good reason if a lot of space had to stay free
        return new VideoPlayer(new StreamSource(() -> Minecraft.getInstance().getResourceManager().open(location), PersephoneDirectories.getTempDirectory(), false, 0L), location.toString());
    }

    /**
     * Plays a video from the internet. It can have any size, and the download can take as long as it needs, see {@link WebLimits#VIDEO}. The URL has to lead directly to the video file, so the page of
     * a video website doesn't work. If the video can't get loaded or played, nothing gets thrown here, see {@link #getErrorMessage()} and
     * {@link VideoPlayerListener#onFailed(VideoPlayer, Exception)}.<br>
     * {@link #ofUrl(String, WebLimits)} is for stricter limits, and also explains when the video starts and how much space it needs on the drive.
     */
    @NotNull
    public static VideoPlayer ofUrl(@NotNull String url) {
        return ofUrl(url, WebLimits.VIDEO);
    }

    /**
     * Plays a video from the internet. It starts as soon as enough of it is downloaded. The whole video gets downloaded as fast as possible, and only once, also if it loops. The URL has to lead
     * directly to the video file, so the page of a video website doesn't work.
     *
     * <p>Many MP4 files have their index at the end, so they can only start when everything is downloaded. Programs that make videos often have an option against that, called "fast start" or "web
     * optimized" (<code>-movflags +faststart</code> in FFmpeg).</p>
     *
     * <p>The video is in a temporary file on the drive while the player is open. It stops loading before less than 2 GB are free there. If that happens, or if the download fails or reaches one of the
     * limits, the part that is there already still plays. The player fails as soon as it has to read the missing part, which is normally one or two seconds before the picture gets there. Nothing gets thrown here, see
     * {@link #getErrorMessage()} and {@link VideoPlayerListener#onFailed(VideoPlayer, Exception)}.</p>
     *
     * @param limits How big the video can be and how long the server can take, normally {@link WebLimits#VIDEO}. The overall timeout is for the whole download, so it has to be long enough for slow
     *               connections.
     */
    @NotNull
    public static VideoPlayer ofUrl(@NotNull String url, @NotNull WebLimits limits) {
        Objects.requireNonNull(url);
        Objects.requireNonNull(limits);
        return new VideoPlayer(new StreamSource(() -> WebUtils.openStream(url, limits), PersephoneDirectories.getTempDirectory(), true, StreamSource.RESERVED_SPACE), WebUrls.hideSecrets(url));
    }

    /**
     * Plays a video from a stream that is open already. {@link #ofSource(ByteSource, String)} is better for everything that can read at any position, because nothing gets copied then.
     *
     * <p>The whole stream gets copied into a temporary file, no matter how much of the video gets watched. The video can already play in the meantime. Like a
     * {@linkplain #ofUrl(String, WebLimits) web video}, it stops loading before less than 2 GB are free on the drive, and the player fails as soon as it gets to the missing part.</p>
     *
     * <p>The stream belongs to the player from now on, so don't use or close it anymore. The player closes it when everything is copied. After {@link #close()}, the stream gets closed as soon as its
     * current read is done.</p>
     *
     * @param name Only for log messages.
     */
    @NotNull
    public static VideoPlayer ofStream(@NotNull InputStream in, @NotNull String name) {
        return new VideoPlayer(new StreamSource(new StreamSource.OpenStream(Objects.requireNonNull(in)), PersephoneDirectories.getTempDirectory(), false, StreamSource.RESERVED_SPACE), name);
    }

    /**
     * Plays a video from a stream that gets opened in the background, so opening it can take a while. That's also how to play web videos that need a special request. If the opener or the stream
     * throws an exception, the player fails, see {@link #getErrorMessage()} and {@link VideoPlayerListener#onFailed(VideoPlayer, Exception)}.
     *
     * <p>The whole stream gets copied into a temporary file as fast as possible, no matter how much of the video gets watched. The video can already play in the meantime. Like a
     * {@linkplain #ofUrl(String, WebLimits) web video}, it stops loading before less than 2 GB are free on the drive, and the player fails as soon as it gets to the missing part.</p>
     *
     * <p>The player closes the stream when everything is copied. After {@link #close()}, the stream gets closed as soon as its current read is done.</p>
     *
     * @param opener Only gets called once.
     * @param name Only for log messages.
     */
    @NotNull
    public static VideoPlayer ofStream(@NotNull IoSupplier<InputStream> opener, @NotNull String name) {
        return new VideoPlayer(new StreamSource(Objects.requireNonNull(opener)::get, PersephoneDirectories.getTempDirectory(), false, StreamSource.RESERVED_SPACE), name);
    }

    /**
     * Plays a video from anything that can read at any position, like an {@link de.keksuccino.persephone.media.video.container.ArrayByteSource ArrayByteSource} for a video in the memory. Nothing gets
     * copied to the drive.
     *
     * @param source Belongs to the player from now on and gets closed together with it, so every player needs its own source. If it still downloads the video, it has to implement
     *               {@link ByteSource#available(long)}. Otherwise, the player doesn't notice that it has to wait: the picture and the sound don't stop together, and going to another position has to
     *               wait too.
     * @param name Only for log messages.
     */
    @NotNull
    public static VideoPlayer ofSource(@NotNull ByteSource source, @NotNull String name) {
        return new VideoPlayer(new SharedSource(Objects.requireNonNull(source)), name);
    }

    /**
     * Makes the first video with 8 bits per color start faster and smoother, especially on slow computers. Call it while the game starts if videos are a fixed part of the mod, like the background of a menu.
     * Without it, the first video can need one or two seconds until its first picture if it starts while a world gets loaded. It's useless right before a video starts, and it needs several seconds of CPU time in the background, so don't call it if there may never be a video. {@link VideoDecoders#warmUp(VideoCodec...)} explains the details.<br>
     * Players do the same on their own for videos that get opened some seconds before they start.
     *
     * @param codecs The codecs of the videos, the most important one first. None for all of them.
     */
    public static void warmUp(@NotNull VideoCodec @NotNull ... codecs) {
        VideoDecoders.warmUp(codecs);
    }

    /**
     * Like {@link #warmUp(VideoCodec...)}, but for videos with a certain number of bits per color. Videos with 10 bits need other code than the ones with 8 bits. All HDR videos have at least 10, and many normal AV1 videos too.
     *
     * @param bitDepth 8, 10 or 12. VP8 only has 8.
     */
    public static void warmUp(@NotNull VideoCodec codec, int bitDepth) {
        VideoDecoders.warmUp(codec, bitDepth);
    }

    private VideoPlayer(@NotNull MediaSource source, @NotNull String name) {
        Objects.requireNonNull(name);
        this.texture = new VideoTexture();
        this.soundVolume = new SoundVolume();
        // The threads only know the engine and not the player, otherwise forgotten players would never get garbage collected
        PlaybackEngine engine = new PlaybackEngine(source, new TextureSink(this.texture), new OpenAlAudioOutput(this.soundVolume), new ListenerCaller(new WeakReference<>(this), name), ClientExecutor.INSTANCE, AudioThread.INSTANCE::wake, System::nanoTime, LoopMemory.SHARED, PictureMemory.SHARED);
        this.engine = engine;
        this.subtitles = new VideoSubtitles(source, engine, name, this.texture.getLabel() + " subtitles");
        this.cleanable = CLEANER.register(this, new ForgottenPlayer(engine, this.subtitles, name, Services.PLATFORM.isDevelopmentEnvironment() ? new Throwable("The player got created here") : null));
        DaemonThreads.start("Persephone-VideoPlayer", () -> engine.getWorker().run());
        VideoPlayers.add(this);
    }

    // -------- Controls --------

    /**
     * Starts the video or goes on after a pause. Starts again from the beginning if the video ended.
     */
    @Override
    public void play() {
        this.engine.play();
    }

    @Override
    public void pause() {
        this.engine.pause();
    }

    public void togglePause() {
        this.engine.togglePause();
    }

    /**
     * Stops the video, goes back to its start and resets {@link #getCompletedPlayCycles()}.
     */
    @Override
    public void stop() {
        this.engine.stop();
    }

    /**
     * Goes to exactly the given time. Can take a moment if the last key frame is far away. A video that plays goes on from there. A video that doesn't play only shows
     * the new picture and waits for {@link #play()}, also if it ended before.
     *
     * @param seconds Times outside of the video count as its start or its end.
     */
    public void seek(double seconds) {
        this.engine.seek(toMicros(seconds), true);
    }

    /**
     * Goes to the last key frame before the given time, which can be some seconds too early, but is much faster than {@link #seek(double)}. Good for dragging a seek bar. A video that plays goes on
     * from there. A video that doesn't play only shows the new picture.
     *
     * @param seconds Times outside of the video count as its start or its end.
     */
    public void seekFast(double seconds) {
        this.engine.seek(toMicros(seconds), false);
    }

    /**
     * Goes forward by the given time, or back if it's negative, but never further than the start or the end of the video. Goes to exactly this time, like {@link #seek(double)}.
     */
    public void seekBy(double seconds) {
        this.engine.seekBy(toMicros(seconds));
    }

    /**
     * Shows the next picture. Pauses the video if it plays.
     */
    public void stepForward() {
        this.engine.stepForward();
    }

    /**
     * Changes how fast the video plays. Also changes the pitch of the sound, except if {@link #setPreservingPitch(boolean)} is enabled.
     *
     * @param speed {@link #MIN_SPEED} to {@link #MAX_SPEED}, 1 is normal. Other values get clamped.
     */
    public void setSpeed(double speed) {
        this.engine.setSpeed(Double.isNaN(speed) ? 1.0D : Math.clamp(speed, MIN_SPEED, MAX_SPEED));
    }

    public double getSpeed() {
        return this.engine.getSpeed();
    }

    /**
     * If voices and music keep their normal pitch while the video plays faster or slower, see {@link #setSpeed(double)}. Otherwise, fast videos sound higher and slow ones deeper, like a tape. Disabled by default,
     * and can get changed at any time. It makes no difference at normal speed.
     *
     * <p>{@link de.keksuccino.persephone.media.audio.TimeStretcher} does the work, which also works for other sounds. Very slow music sounds a bit rough with it.</p>
     */
    public void setPreservingPitch(boolean preservingPitch) {
        this.engine.setPreservingPitch(preservingPitch);
    }

    public boolean isPreservingPitch() {
        return this.engine.isPreservingPitch();
    }

    public void setLooping(boolean looping) {
        this.engine.setLoop(looping);
    }

    public boolean isLooping() {
        return this.engine.isLooping();
    }

    /**
     * If the video should pause while the game is paused, like most sounds of Minecraft do. That's only the case in singleplayer worlds, for example in the pause menu. It goes on by itself afterwards, so
     * {@link #isPlaying()} stays true in the meantime, and only {@link #getState()} tells that it's paused. Disabled by default.
     */
    public void setPausingWithGame(boolean pausingWithGame) {
        this.pausingWithGame = pausingWithGame;
    }

    public boolean isPausingWithGame() {
        return this.pausingWithGame;
    }

    // -------- Sound --------

    /**
     * Changes the volume of the video. The volume settings of Minecraft get applied on top of this, see {@link #setSoundSource(SoundSource)}.
     *
     * @param volume 0 to 1. Other values get clamped.
     */
    public void setVolume(float volume) {
        this.soundVolume.volume = Float.isNaN(volume) ? 1.0F : Math.clamp(volume, 0.0F, 1.0F);
    }

    public float getVolume() {
        return this.soundVolume.volume;
    }

    /**
     * Doesn't change the volume that got set.
     */
    public void setMuted(boolean muted) {
        this.soundVolume.muted = muted;
    }

    public boolean isMuted() {
        return this.soundVolume.muted;
    }

    /**
     * Which volume setting of Minecraft gets used for the sound of the video, additionally to the master volume. By default, that's only the master volume.
     */
    public void setSoundSource(@NotNull SoundSource soundSource) {
        this.soundVolume.soundSource = Objects.requireNonNull(soundSource);
    }

    @NotNull
    public SoundSource getSoundSource() {
        return this.soundVolume.soundSource;
    }

    // -------- Playback --------

    @NotNull
    public VideoPlayerState getState() {
        return this.engine.getState();
    }

    /**
     * If the video plays or will do so as soon as it can, for example when it's loaded.
     */
    @Override
    public boolean isPlaying() {
        return this.engine.isPlayRequested();
    }

    /**
     * If the video waits somewhere in the middle for the next {@link #play()}. Also true when the position got changed while it didn't play.
     */
    @Override
    public boolean isPaused() {
        return this.engine.isPaused();
    }

    /**
     * How many times the video got played completely since it got stopped the last time. Loops count too.
     */
    @Override
    public int getCompletedPlayCycles() {
        return this.engine.getCompletedCycles();
    }

    /**
     * The current position in the video, in seconds. Starts at 0 again with every loop, and stays at the end after the video ended. Right after a seek, it already is the new position, even if the
     * picture isn't there yet, see {@link #getPictureTime()}.
     */
    public double getCurrentTime() {
        return this.engine.getTime() / MICROS_PER_SECOND;
    }

    /**
     * Time of the picture that is on screen, in seconds, or -1 if there is none yet. That's how to find out if the pictures keep up with {@link #getCurrentTime()}.
     */
    public double getPictureTime() {
        long time = this.engine.getPictureTime();
        return (time >= 0L) ? (time / MICROS_PER_SECOND) : -1.0D;
    }

    /**
     * The duration of the video in seconds, or 0 as long as it isn't known. A few videos only tell it once they got played to their end.
     */
    public double getDuration() {
        return this.engine.getDuration() / MICROS_PER_SECOND;
    }

    // -------- Video --------

    /**
     * If the size and the tracks of the video are known. The first picture can still be missing then, and the state is {@link VideoPlayerState#LOADING} until it's there.<br>
     * This never gets true if the video fails before that. So code that waits for it also has to check {@link #getError()}.
     */
    public boolean isLoaded() {
        MediaInfo info = this.engine.info;
        // A few files don't tell their size, so it's only known once the first picture is there
        return (info != null) && (info.width() > 0) && (info.height() > 0);
    }

    /**
     * The width the video should get shown with. Returns 0 as long as the video isn't loaded.
     */
    @Override
    public int getWidth() {
        MediaInfo info = this.engine.info;
        return (info != null) ? info.width() : 0;
    }

    /**
     * The height the video should get shown with. Returns 0 as long as the video isn't loaded.
     */
    @Override
    public int getHeight() {
        MediaInfo info = this.engine.info;
        return (info != null) ? info.height() : 0;
    }

    /**
     * The average frame rate. Returns 0 if the file doesn't tell it, which is normal for MKV and WebM files without a fixed frame rate.
     */
    public double getFramesPerSecond() {
        MediaInfo info = this.engine.info;
        return (info != null) ? info.framesPerSecond() : 0.0D;
    }

    /**
     * All tracks of one type in the order of the file. Also contains the ones that can't get played, see {@link TrackInfo#problem()}. Empty as long as the video isn't loaded.
     */
    @NotNull
    public List<TrackInfo> getTracks(@NotNull TrackType type) {
        MediaInfo info = this.engine.info;
        return (info != null) ? info.tracks().stream().filter(track -> track.type() == type).toList() : List.of();
    }

    /**
     * What the file says about its pictures, like their codec, real size and colors. Some files only have a part of that, and the rest is in the pictures themselves. NULL as long as the video isn't
     * loaded.
     */
    @Nullable
    public VideoTrackInfo getVideoTrackInfo() {
        MediaInfo info = this.engine.info;
        return (info != null) ? info.videoDetails() : null;
    }

    /**
     * What the file says about its audio tracks, like their sample rate and channels. {@link #getTracks(TrackType)} also has the tracks that can't get played, these are only the other ones. Empty as
     * long as the video isn't loaded.
     */
    @NotNull
    public List<AudioTrackInfo> getAudioTrackInfos() {
        MediaInfo info = this.engine.info;
        return (info != null) ? info.audioDetails() : List.of();
    }

    /**
     * What the file says about its subtitle tracks, like their format. {@link #getTracks(TrackType)} also has the tracks that can't get shown, these are only the other ones. Empty as long as the video
     * isn't loaded.
     */
    @NotNull
    public List<SubtitleTrackInfo> getSubtitleTrackInfos() {
        MediaInfo info = this.engine.info;
        return (info != null) ? info.subtitleDetails() : List.of();
    }

    /**
     * The audio track that plays, or NULL if the video plays without sound. As long as the video isn't loaded, it's the one that somebody chose already, or NULL.
     */
    @Nullable
    public TrackInfo getAudioTrack() {
        return this.engine.getAudioSelection();
    }

    /**
     * Changes the language of the video, for example. A playing video doesn't stop for that, the old track can be heard until the new one is ready.
     *
     * @param track One of {@link #getTracks(TrackType)} that can get played, or NULL to not decode any sound. Use {@link #setMuted(boolean)} for turning the sound off for a moment.
     * @throws IllegalArgumentException If it's no audio track. Also if the video doesn't have this track or can't play it, but only if the video is loaded already. While it still loads, nothing gets
     *                                  thrown for such a track, and the default one plays later.
     */
    public void setAudioTrack(@Nullable TrackInfo track) {
        if ((track != null) && (track.type() != TrackType.AUDIO)) throw new IllegalArgumentException("This is no audio track");
        this.engine.selectAudio(track);
    }

    /**
     * If the video plays with sound, so {@link #getAudioTrack()} isn't NULL. Muting it or a volume of 0 doesn't matter. Normally false until the video is loaded, and always false after choosing NULL
     * with {@link #setAudioTrack(TrackInfo)}, even if the file has sound. {@link #getTracks(TrackType)} tells what is in the file, and {@link #getAudioProblem()} why it doesn't play.
     */
    public boolean hasAudio() {
        return this.getAudioTrack() != null;
    }

    /**
     * Tells the user why the video plays without sound even though it has some, or why the last chosen track doesn't play. NULL if everything is fine.
     */
    @Nullable
    public Component getAudioProblem() {
        VideoFormatException problem = this.engine.getAudioProblem();
        return (problem != null) ? VideoErrorMessages.get(problem) : null;
    }

    /**
     * Tells why the video can't get played, or NULL if there was no error. It's a {@link VideoFormatException} if something is wrong with the video itself.
     */
    @Nullable
    public Exception getError() {
        return this.engine.getError();
    }

    /**
     * Tells the user why the video can't get played, or NULL if there was no error. The exception itself is in {@link #getError()}.
     */
    @Nullable
    public Component getErrorMessage() {
        Exception error = this.engine.getError();
        return (error != null) ? VideoErrorMessages.get(error) : null;
    }

    // -------- Subtitles --------

    /**
     * Shows subtitles of the video itself. By default, there are none. A player shows either a track or a file, so this replaces {@link #setSubtitleFile(SubtitleFile)}. If the video isn't loaded yet, they appear as soon as it is.
     *
     * @param track One of {@link #getTracks(TrackType)} that can get played, or NULL for no subtitles.
     * @throws IllegalArgumentException If it's no subtitle track. Also if the video doesn't have this track or can't show it, but only if the video is loaded already. While it still loads, nothing
     *                                  gets thrown for such a track, and there are no subtitles later.
     */
    public void setSubtitleTrack(@Nullable TrackInfo track) {
        if ((track != null) && (track.type() != TrackType.SUBTITLES)) throw new IllegalArgumentException("This is no subtitle track");
        this.subtitles.setTrack(track);
    }

    /**
     * Returns NULL if the video shows no subtitles, or the ones of a file.
     */
    @Nullable
    public TrackInfo getSubtitleTrack() {
        return this.subtitles.getTrack();
    }

    /**
     * Shows subtitles from a separate file. A player shows either a track or a file, so this replaces {@link #setSubtitleTrack(TrackInfo)}.<br>
     * The file gets loaded in the background once somebody watches the video. If it's missing or broken, nothing gets thrown here. The video has no subtitles then, and {@link #getSubtitleProblem()}
     * tells why. Setting the file again tries it again.
     *
     * @param file NULL for no subtitles at all, so this also turns off a track of the video.
     */
    public void setSubtitleFile(@Nullable SubtitleFile file) {
        this.subtitles.setFile(file);
    }

    /**
     * Returns NULL if the video shows no subtitles, or the ones of a track. Also if the file couldn't get loaded, see {@link #getSubtitleProblem()}.
     */
    @Nullable
    public SubtitleFile getSubtitleFile() {
        return this.subtitles.getFile();
    }

    /**
     * Shows the subtitles later than they should, or earlier if it's negative. For files that got made for a slightly different version of the video.
     */
    public void setSubtitleDelay(double seconds) {
        this.subtitles.setDelay(toMicros(seconds));
    }

    /**
     * In seconds, see {@link #setSubtitleDelay(double)}.
     */
    public double getSubtitleDelay() {
        return this.subtitles.getDelay() / MICROS_PER_SECOND;
    }

    /**
     * Sets the look of simple subtitles, which fonts they can use, and if only translations of signs and similar things show up, see {@link SubtitleOptions}. Works at any time, also before the video is
     * loaded. The subtitles get opened again in the background after every change, so don't change them in every frame.
     */
    public void setSubtitleOptions(@NotNull SubtitleOptions options) {
        this.subtitles.setOptions(Objects.requireNonNull(options));
    }

    @NotNull
    public SubtitleOptions getSubtitleOptions() {
        return this.subtitles.getOptions();
    }

    /**
     * Draws the subtitles into the texture of the video. Disabled by default, and can get changed at any time.
     *
     * <p><b>Enable this if the video gets shown with {@link #getTextureLocation()}</b>, for example in the world. Otherwise, there are no subtitles, because only
     * {@link #render(GuiGraphicsExtractor, float, float, float, float, VideoScaling) render} draws them on its own.</p>
     *
     * <p>Leave it disabled if only {@code render} shows the video. It draws the subtitles above the video, as sharp as the screen allows it. In the texture, they only have the resolution of the
     * video.</p>
     */
    public void setSubtitlesInTexture(boolean subtitlesInTexture) {
        this.subtitles.setInVideo(subtitlesInTexture);
    }

    public boolean areSubtitlesInTexture() {
        return this.subtitles.isInVideo();
    }

    /**
     * Tells the user why the last chosen subtitles don't get shown, or NULL if everything is fine.
     */
    @Nullable
    public Component getSubtitleProblem() {
        Exception problem = this.subtitles.getProblem();
        return (problem != null) ? VideoErrorMessages.getForSubtitles(problem) : null;
    }

    // -------- Chapters --------

    /**
     * All chapters of the video, sorted by their start, see {@link Chapter}. Empty if there are none, and as long as the video isn't loaded, apart from
     * the ones of {@link #setChapters(List)}.<br>
     * The chapters of a web video can be at the end of its file. The video doesn't wait for them, so they show up later then, or get their names later. Until something changes, this always returns the same
     * list, so it's cheap to ask for it in every frame.
     */
    @NotNull
    public List<Chapter> getChapters() {
        return this.engine.getChapters();
    }

    /**
     * Gives the video other chapters than the ones in its file, or some at all if the file has none. Works at any time, also before the video is loaded.
     *
     * @param chapters {@link Chapter#of(double, String)} creates them. The order doesn't matter, and the ones behind the end of the video get left out. Empty for no chapters, NULL to use the ones of the
     *                 file again.
     */
    public void setChapters(@Nullable List<Chapter> chapters) {
        this.engine.setChapters((chapters != null) ? List.copyOf(chapters) : null);
    }

    /**
     * The chapter at the {@linkplain #getCurrentTime() current position}. If chapters are inside of each other, it's the innermost one. NULL if there is none at this position, because the video has no
     * chapters, or because there is a gap between two of them. {@link VideoPlayerListener#onChapterChanged(VideoPlayer, Chapter)} tells when it changes.
     */
    @Nullable
    public Chapter getChapter() {
        return this.engine.getChapter();
    }

    /**
     * Goes to the start of a chapter. Works like {@link #seek(double)}, but doesn't show the last picture of the chapter before if the new one starts while that is still visible, which is the normal case. So
     * this is better than a seek to {@link Chapter#startSeconds()}. Only pictures that stay for a while, like slides, belong to both chapters.
     *
     * @param chapter Normally one of {@link #getChapters()}, but only its start matters.
     */
    public void seekToChapter(@NotNull Chapter chapter) {
        this.engine.seekToStart(chapter.startNanos() / 1000L);
    }

    /**
     * Goes to the start of the next chapter. After the last one, a {@linkplain #isLooping() looping} video goes to its start, and every other video stays where it is.
     *
     * @return If the video goes to another position. False if there is no next chapter, or no chapters at all.
     */
    public boolean seekToNextChapter() {
        return this.engine.seekToNextChapter();
    }

    /**
     * Goes to the start of the current chapter. If that was less than 3 seconds ago, it goes to the chapter before instead, so calling this several times in a row goes back further and further. In front
     * of the first chapter, there is only the start of the video.
     *
     * @return If the video goes to another position. False if it has no chapters.
     */
    public boolean seekToPreviousChapter() {
        return this.engine.seekToPreviousChapter();
    }

    /**
     * Goes to the end of the current chapter, for example to skip the credits, see {@link Chapter#type()}. That's not always the same as {@link #seekToNextChapter()}, because there can be a part without a
     * chapter in between. Skipping the last chapter ends the video, or starts its next loop.
     *
     * @return If the video goes to another position. False if there is no chapter at the current one.
     */
    public boolean skipChapter() {
        return this.engine.skipChapter();
    }

    // -------- Rendering --------

    /**
     * Renders the video with its subtitles in the GUI. Draws nothing as long as there is no picture or after closing the player. After an error, it still draws the last picture. Only for the main
     * thread.
     *
     * <p><b>Has to get called in every frame that shows the video, also while there is no picture yet.</b> The player only prepares pictures while somebody asks for them, so waiting
     * for the first one before calling this would take forever.</p>
     *
     * <p>For showing the video somewhere else than in the GUI, there is {@link #getTextureLocation()}.</p>
     *
     * @param x The left edge of the area for the video. Like all other sizes and positions here, it's in GUI units.
     * @param scaling What happens if the area has other proportions than the video.
     */
    public void render(@NotNull GuiGraphicsExtractor graphics, float x, float y, float width, float height, @NotNull VideoScaling scaling) {
        this.render(graphics, x, y, width, height, scaling, 0xFFFFFFFF);
    }

    /**
     * Renders the video with its subtitles in the GUI, but changes its color or makes it transparent. Everything else is the same as for
     * {@link #render(GuiGraphicsExtractor, float, float, float, float, VideoScaling) render}, so this also has to get called in every frame that shows the video, and only in the main thread.
     *
     * @param color An ARGB color that gets multiplied with the pixels. White with a lower alpha makes the video transparent, for example to fade it in.
     */
    public void render(@NotNull GuiGraphicsExtractor graphics, float x, float y, float width, float height, @NotNull VideoScaling scaling, int color) {
        Identifier location = this.getTextureLocation();
        if ((location == null) || (width <= 0.0F) || (height <= 0.0F)) return;
        // Always known as soon as there is a picture
        int videoWidth = this.getWidth();
        int videoHeight = this.getHeight();
        switch (scaling) {
            case STRETCH -> {
                GuiTextures.blit(graphics, location, x, y, width, height, color);
                this.subtitles.render(graphics, x, y, width, height, width, height, color);
            }
            case COVER -> {
                float scale = Math.max(width / videoWidth, height / videoHeight);
                GuiTextures.blitCover(graphics, location, x, y, width, height, videoWidth, videoHeight, color);
                this.subtitles.render(graphics, x, y, width, height, videoWidth * scale, videoHeight * scale, color);
            }
            case FIT -> {
                float scale = (float) GeometryUtils.getFitScale(videoWidth, videoHeight, width, height);
                float fittedWidth = videoWidth * scale;
                float fittedHeight = videoHeight * scale;
                float fittedX = x + ((width - fittedWidth) / 2.0F);
                float fittedY = y + ((height - fittedHeight) / 2.0F);
                GuiTextures.blit(graphics, location, fittedX, fittedY, fittedWidth, fittedHeight, color);
                this.subtitles.render(graphics, fittedX, fittedY, fittedWidth, fittedHeight, fittedWidth, fittedHeight, color);
            }
        }
    }

    /**
     * Returns the location of the texture that shows the video, for rendering it somewhere else than in the GUI, like in the world. NULL if there is no picture yet or if the player is closed. The
     * location never changes once it's there. After an error, the texture still shows the last picture.
     *
     * <p><b>Has to get called in every frame that shows the video, also while it returns NULL.</b> That's how the player knows that somebody watches. Without a call, the texture doesn't get a new
     * picture in this frame, and after 2 seconds, the pictures don't get decoded anymore. The picture changes right before the game renders the frame.</p>
     *
     * <p>Always render the whole texture with the proportions of {@link #getWidth()} and {@link #getHeight()}. The size of the texture itself can be different, because some videos have pixels that
     * aren't square. The texture only has subtitles after enabling {@link #setSubtitlesInTexture(boolean)}.</p>
     */
    @Override
    @Nullable
    public Identifier getTextureLocation() {
        // The texture doesn't exist anymore then, and Minecraft would search a file for it
        if (this.engine.closed) return null;
        this.textureRequested = true;
        return this.texture.getLocation();
    }

    /**
     * Gets called by {@link VideoPlayers} right before the game renders a frame. Shows the current picture if somebody wants to see it.
     */
    void update(boolean gamePaused) {
        this.engine.setSuspended(gamePaused && this.pausingWithGame);
        if (!this.textureRequested) {
            this.engine.skipFrame();
            return;
        }
        this.textureRequested = false;
        try {
            this.engine.renderFrame();
            this.subtitles.update(this.texture);
        } catch (RuntimeException ex) {
            // For example, the GPU has no memory left for the texture. That's no reason to crash the game
            this.engine.fail(ex);
        }
    }

    // -------- Listeners --------

    /**
     * Adds a listener that gets told what the player does. It doesn't miss anything if it gets added in the main thread right after creating the player. Later or in another thread, the video can be
     * loaded or failed already, so also check {@link #getState()}.
     *
     * <p><b>Something still has to keep a reference to the player, a listener isn't enough.</b> If nothing references the player anymore, it gets garbage collected at some point. The video stops
     * then, and the listener never hears anything again.</p>
     */
    public void addListener(@NotNull VideoPlayerListener listener) {
        this.listeners.add(Objects.requireNonNull(listener));
    }

    public void removeListener(@NotNull VideoPlayerListener listener) {
        this.listeners.remove(listener);
    }

    // -------- Closing --------

    /**
     * Stops the video for good and frees everything. Has to get called for every player that nobody needs anymore, also after an error. Otherwise, the video goes on with its sound, and its file and
     * its threads stay open.<br>
     * The file of the video gets closed right away, so it can get moved or deleted. Everything else gets freed in the background. Closing it again does nothing.
     */
    @Override
    public void close() {
        // Comes first, because closing the file would look like a problem of the subtitles
        this.subtitles.close();
        this.engine.close();
        this.cleanable.clean();
    }

    public boolean isClosed() {
        return this.engine.closed;
    }

    private static long toMicros(double seconds) {
        // Rounding turns NaN into 0. The limits are far away from an overflow
        return Math.round(Math.max(-1.0E15D, Math.min(1.0E15D, seconds * MICROS_PER_SECOND)));
    }

    private record TextureSink(@NotNull VideoTexture texture) implements PictureSink {

        @Override
        public void stage(@NotNull DecodedPicture picture) {
            this.texture.stage(picture);
        }

        @Override
        @NotNull
        public UploadResult uploadStaged(@Nullable DecodedPicture picture) {
            return this.texture.uploadStaged(picture);
        }

        @Override
        public void close() {
            this.texture.close();
        }

    }

    private record ListenerCaller(@NotNull WeakReference<VideoPlayer> player, @NotNull String videoName) implements PlaybackEngine.Listener {

        private void call(@NotNull BiConsumer<VideoPlayer, VideoPlayerListener> event) {
            VideoPlayer player = this.player.get();
            if (player == null) return;
            for (VideoPlayerListener listener : player.listeners) event.accept(player, listener);
        }

        @Override
        public void onStateChanged(@NotNull VideoPlayerState oldState, @NotNull VideoPlayerState newState) {
            this.call((player, listener) -> listener.onStateChanged(player, oldState, newState));
        }

        @Override
        public void onLooped(int completedCycles) {
            this.call((player, listener) -> listener.onLooped(player, completedCycles));
        }

        @Override
        public void onEnded() {
            this.call((player, listener) -> listener.onEnded(player));
        }

        @Override
        public void onChapterChanged(@Nullable Chapter chapter) {
            this.call((player, listener) -> listener.onChapterChanged(player, chapter));
        }

        @Override
        public void onFailed(@NotNull Exception problem) {
            // The game doesn't run this anymore while it shuts down, which cancels web videos that still get loaded, so that doesn't get logged as an error
            LOGGER.error("[PERSEPHONE] Failed to play video: {}", this.videoName, problem);
            this.call((player, listener) -> listener.onFailed(player, problem));
        }

    }

    /**
     * Runs when a player got garbage collected or closed. Must not know the player, because it would never get garbage collected then.
     *
     * @param creation Where the player got created, or NULL if nobody should get warned.
     */
    private record ForgottenPlayer(@NotNull PlaybackEngine engine, @NotNull VideoSubtitles subtitles, @NotNull String videoName, @Nullable Throwable creation) implements Runnable {

        @Override
        public void run() {
            if (this.engine.closed) return;
            if (this.creation != null) LOGGER.warn("[PERSEPHONE] A video player never got closed, so its video stopped once nothing used the player anymore: {}", this.videoName, this.creation);
            this.subtitles.close();
            this.engine.close();
        }

    }

    /**
     * The volume of the player together with the volume settings of Minecraft. The audio thread asks for it all the time, so changes are audible right away.
     */
    private static final class SoundVolume implements DoubleSupplier {

        private volatile float volume = 1.0F;
        private volatile boolean muted;
        private volatile SoundSource soundSource = SoundSource.MASTER;

        @Override
        public double getAsDouble() {
            return this.muted ? 0.0D : (this.volume * Minecraft.getInstance().options.getFinalSoundSourceVolume(this.soundSource));
        }

    }

}
