package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.file.PersephoneDirectories;
import de.keksuccino.persephone.math.GeometryUtils;
import de.keksuccino.persephone.media.Playable;
import de.keksuccino.persephone.media.subtitle.SubtitleOptions;
import de.keksuccino.persephone.media.video.VideoCodec;
import de.keksuccino.persephone.media.video.VideoDecoders;
import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.container.ByteSource;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import de.keksuccino.persephone.media.video.container.TrackType;
import de.keksuccino.persephone.media.video.decoder.DecodedPicture;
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
 * Plays MP4, WebM and MKV videos with AV1, VP9 or VP8 pictures and Opus or Vorbis audio, completely in Java and without any other mod or native library:
 *
 * <pre>{@code
 * VideoPlayer player = VideoPlayer.ofResource(Identifier.fromNamespaceAndPath("mymod", "videos/intro.webm"));
 * player.setLooping(true);
 * player.play();
 * // In every frame
 * player.render(graphics, 0, 0, screen.width, screen.height, VideoScaling.COVER);
 * // When nobody needs it anymore
 * player.close();
 * }</pre>
 *
 * <p>The video gets loaded in the background right after creating the player, which then shows its first picture. {@link #play()} starts it. All methods can get called by any thread, at any time and in
 * any order, except where something else is written: calls while the video still loads get done as soon as it's loaded, only the last one of many seeks counts, and calls after closing the player or
 * after an error do nothing. Several players can play at the same time. All times are seconds.</p>
 *
 * <p>To show the video somewhere else than in the GUI, like in the world, render the texture of {@link #getTextureLocation()}. The player notices through these calls that somebody watches. Without them,
 * the video goes on, also its sound, loops and listeners, but after 2 seconds its pictures don't get decoded anymore. They are back in sync shortly after the next call. A player that didn't play for 30
 * seconds frees its decoders and their memory, and starts them again when they are needed.</p>
 *
 * <p>Players have to get closed when nobody needs them anymore. When the game closes, all of them get closed on their own.</p>
 *
 * <h2>Languages and Subtitles</h2>
 * <p>{@link #getTracks(TrackType)} lists the audio and subtitle tracks of a video with their languages, and {@link #setAudioTrack(TrackInfo)} and {@link #setSubtitleTrack(TrackInfo)} change them at any time, also while the
 * video plays. {@link TrackNames} has names for them that people can choose from. Subtitles can also come from an own file. By default, the video plays its main audio track without subtitles.</p>
 *
 * <pre>{@code
 * player.setSubtitleFile(SubtitleFile.ofResource(Identifier.fromNamespaceAndPath("mymod", "videos/intro.ass")));
 * // As soon as the video is loaded
 * for (TrackInfo track : player.getTracks(TrackType.AUDIO)) {
 *     if (track.isPlayable() && "de".equals(track.language())) player.setAudioTrack(track);
 * }
 * }</pre>
 *
 * <h2>Supported Videos</h2>
 * <ul>
 *     <li><b>File:</b> MP4, WebM and MKV. The content of the file counts, not its name. The codecs inside matter just as much: most MP4 files use H.264 and AAC, which are not supported.</li>
 *     <li><b>Video:</b> AV1, VP9 and VP8 with 8-bit 4:2:0 colors and SDR. Not supported are other codecs like H.264 and H.265, 10-bit, 12-bit, 4:2:2, 4:4:4 and HDR. Transparent videos play without their transparency.</li>
 *     <li><b>Audio:</b> Opus and Vorbis with mono or stereo, but not other codecs like AAC and MP3, and no surround sound. The video plays without sound then, see {@link #getAudioProblem()}.</li>
 *     <li><b>Subtitles:</b> ASS, SSA, SRT and PGS (the images of Blu-ray discs), as tracks in MKV files or in own files. Not supported are subtitle tracks in MP4 files and other formats like VobSub and WebVTT.</li>
 *     <li><b>Size:</b> up to 8.9 million pixels, like 4096x2176, and up to 8192 pixels per side.</li>
 * </ul>
 *
 * <p><b>Stay below 4K if you can.</b> The CPU does all of the decoding, so 4K can be too much for slow computers. 1080p is the safest choice, 1440p is the highest recommended size. Lower
 * frame rates and bitrates help too.</p>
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
     * Plays a file from the drive. The file is open until the player gets closed.
     */
    @NotNull
    public static VideoPlayer ofFile(@NotNull Path file) {
        return new VideoPlayer(new LocalSource(Objects.requireNonNull(file)), file.toString());
    }

    /**
     * Plays a video from a mod or resource pack, like {@code mymod:videos/intro.webm}. Works as soon as the game shows its loading screen, but not while mods get initialized.
     */
    @NotNull
    public static VideoPlayer ofResource(@NotNull Identifier location) {
        Objects.requireNonNull(location);
        // These videos are on the drive already, so they can't have any size like the ones from the internet. They would stop working for no good reason if a lot of space had to stay free
        return new VideoPlayer(new StreamSource(() -> Minecraft.getInstance().getResourceManager().open(location), PersephoneDirectories.getTempDirectory(), false, 0L), location.toString());
    }

    /**
     * Plays a video from the internet. It can have any size, and the download can take as long as it needs, see {@link WebLimits#VIDEO}.
     *
     * @see #ofUrl(String, WebLimits)
     */
    @NotNull
    public static VideoPlayer ofUrl(@NotNull String url) {
        return ofUrl(url, WebLimits.VIDEO);
    }

    /**
     * Plays a video from the internet. It starts as soon as enough of it is downloaded. The whole video gets downloaded as fast as possible, and only once, also if it loops.<br>
     * Many MP4 files have their index at the end, so they can only start when everything is downloaded. Programs that make videos often have an option against that, called "fast start" or "web
     * optimized" (<code>-movflags +faststart</code> in FFmpeg).<br>
     * The video is on the drive while the player is open. If less than 2 GB are left there, it stops loading, and fails as soon as it gets to the missing part.
     *
     * @param limits The overall timeout is for the whole download, so it has to be long enough for slow connections.
     */
    @NotNull
    public static VideoPlayer ofUrl(@NotNull String url, @NotNull WebLimits limits) {
        Objects.requireNonNull(url);
        Objects.requireNonNull(limits);
        return new VideoPlayer(new StreamSource(() -> WebUtils.openStream(url, limits), PersephoneDirectories.getTempDirectory(), true, StreamSource.RESERVED_SPACE), WebUrls.hideSecrets(url));
    }

    /**
     * Plays a video from a stream that is open already. It gets closed by the player. Needs as much space on the drive as a {@linkplain #ofUrl(String, WebLimits) web video}.
     *
     * @param name Only for log messages.
     */
    @NotNull
    public static VideoPlayer ofStream(@NotNull InputStream in, @NotNull String name) {
        return new VideoPlayer(new StreamSource(new StreamSource.OpenStream(Objects.requireNonNull(in)), PersephoneDirectories.getTempDirectory(), false, StreamSource.RESERVED_SPACE), name);
    }

    /**
     * Plays a video from a stream that gets opened in the background, so opening it can take a while. That's also how to play web videos that need a special request. The stream gets read as fast as
     * possible and closed by the player. Needs as much space on the drive as a {@linkplain #ofUrl(String, WebLimits) web video}.
     *
     * @param opener Only gets called once.
     * @param name Only for log messages.
     */
    @NotNull
    public static VideoPlayer ofStream(@NotNull IoSupplier<InputStream> opener, @NotNull String name) {
        return new VideoPlayer(new StreamSource(Objects.requireNonNull(opener)::get, PersephoneDirectories.getTempDirectory(), false, StreamSource.RESERVED_SPACE), name);
    }

    /**
     * Plays a video from any other source, like the memory. It gets closed by the player.
     *
     * @param name Only for log messages.
     */
    @NotNull
    public static VideoPlayer ofSource(@NotNull ByteSource source, @NotNull String name) {
        return new VideoPlayer(new SharedSource(Objects.requireNonNull(source)), name);
    }

    /**
     * Makes the first video start faster and smoother, especially on slow computers. It needs a few seconds of CPU time in the background for every codec, so it should only get called when
     * a video will most likely get played soon, for example while the game still loads. Calling it again for the same codec does nothing.
     *
     * @param codecs The codecs of the videos, the most important one first. None for all of them.
     */
    public static void warmUp(@NotNull VideoCodec @NotNull ... codecs) {
        VideoDecoders.warmUp(codecs);
    }

    private VideoPlayer(@NotNull MediaSource source, @NotNull String name) {
        Objects.requireNonNull(name);
        this.texture = new VideoTexture();
        this.soundVolume = new SoundVolume();
        // The threads only know the engine and not the player, otherwise forgotten players would never get garbage collected
        PlaybackEngine engine = new PlaybackEngine(source, new TextureSink(this.texture), new OpenAlAudioOutput(this.soundVolume), new ListenerCaller(new WeakReference<>(this), name), ClientExecutor.INSTANCE, AudioThread.INSTANCE::wake, System::nanoTime);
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
     * Goes to exactly the given time. Can take a moment if the last key frame is far away.
     */
    public void seek(double seconds) {
        this.engine.seek(toMicros(seconds), true);
    }

    /**
     * Goes to the last key frame before the given time, which is much faster than {@link #seek(double)}. Good for dragging a seek bar.
     */
    public void seekFast(double seconds) {
        this.engine.seek(toMicros(seconds), false);
    }

    /**
     * Goes forward by the given time, or back if it's negative.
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
     * Also changes the pitch of the sound.
     *
     * @param speed {@link #MIN_SPEED} to {@link #MAX_SPEED}, 1 is normal.
     */
    public void setSpeed(double speed) {
        this.engine.setSpeed(Double.isNaN(speed) ? 1.0D : Math.clamp(speed, MIN_SPEED, MAX_SPEED));
    }

    public double getSpeed() {
        return this.engine.getSpeed();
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
     * The volume settings of Minecraft get applied on top of this, see {@link #setSoundSource(SoundSource)}.
     *
     * @param volume 0 to 1.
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

    public double getCurrentTime() {
        return this.engine.getTime() / MICROS_PER_SECOND;
    }

    /**
     * Time of the picture that is on screen, or -1 if there is none yet. That's how to find out if the pictures keep up with {@link #getCurrentTime()}.
     */
    public double getPictureTime() {
        long time = this.engine.getPictureTime();
        return (time >= 0L) ? (time / MICROS_PER_SECOND) : -1.0D;
    }

    /**
     * Returns 0 as long as the duration isn't known. A few videos only tell it once they got played to their end.
     */
    public double getDuration() {
        return this.engine.getDuration() / MICROS_PER_SECOND;
    }

    // -------- Video --------

    /**
     * If the size and everything else about the video is known.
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
     * Returns 0 if it isn't known, or if the video has no fixed frame rate.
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
     * The audio track that plays, or NULL if the video plays without sound or isn't loaded yet.
     */
    @Nullable
    public TrackInfo getAudioTrack() {
        return this.engine.getAudioSelection();
    }

    /**
     * Changes the language of the video, for example. A playing video doesn't stop for that, the old track can be heard until the new one is ready.
     *
     * @param track One of {@link #getTracks(TrackType)} that can get played, or NULL to not decode any sound. Use {@link #setMuted(boolean)} for turning the sound off for a moment.
     * @throws IllegalArgumentException If the video has no audio track like this, or if it can't get played.
     */
    public void setAudioTrack(@Nullable TrackInfo track) {
        if ((track != null) && (track.type() != TrackType.AUDIO)) throw new IllegalArgumentException("This is no audio track");
        this.engine.selectAudio(track);
    }

    /**
     * If the video plays with sound, see {@link #getAudioProblem()}.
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
     * Like {@link #getError()}, but as a text for the user.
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
     * @throws IllegalArgumentException If the video has no subtitle track like this, or if it can't get shown.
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
     * Shows subtitles from an own file.
     *
     * @param file NULL for no subtitles.
     * @see #setSubtitleTrack(TrackInfo)
     */
    public void setSubtitleFile(@Nullable SubtitleFile file) {
        this.subtitles.setFile(file);
    }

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

    public double getSubtitleDelay() {
        return this.subtitles.getDelay() / MICROS_PER_SECOND;
    }

    public void setSubtitleOptions(@NotNull SubtitleOptions options) {
        this.subtitles.setOptions(Objects.requireNonNull(options));
    }

    @NotNull
    public SubtitleOptions getSubtitleOptions() {
        return this.subtitles.getOptions();
    }

    /**
     * Normally, {@link #render(GuiGraphicsExtractor, float, float, float, float, VideoScaling)} draws the subtitles above the video, as sharp as the screen allows it. Everything else that shows the video only uses its
     * texture, for example in the world. With this, the subtitles are part of the texture instead, but they only have the resolution of the video then.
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

    // -------- Rendering --------

    /**
     * Renders the video in the GUI, or nothing as long as there is no picture. Like {@link #getTextureLocation()}, this has to get called for every frame, also while there is no picture yet.
     */
    public void render(@NotNull GuiGraphicsExtractor graphics, float x, float y, float width, float height, @NotNull VideoScaling scaling) {
        this.render(graphics, x, y, width, height, scaling, 0xFFFFFFFF);
    }

    /**
     * @param color An ARGB color that gets multiplied with the pixels. White with a lower alpha makes the video transparent, for example to fade it in.
     * @see #render(GuiGraphicsExtractor, float, float, float, float, VideoScaling)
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
     * Returns the location of the texture that shows the video, or NULL if there is no picture yet or if the player is closed. It never changes once it's there. After an error, the texture still shows the
     * last picture.<br>
     * Has to get called for every frame that shows the video, no matter where and also while it returns NULL, because that's how the player knows that somebody watches. The picture changes right before
     * the game renders the frame.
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
        if (!this.textureRequested) return;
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
     * Players keep their listeners alive, but listeners don't keep players alive.
     */
    public void addListener(@NotNull VideoPlayerListener listener) {
        this.listeners.add(Objects.requireNonNull(listener));
    }

    public void removeListener(@NotNull VideoPlayerListener listener) {
        this.listeners.remove(listener);
    }

    // -------- Closing --------

    /**
     * Closes the file of the video right away, so it can get moved or deleted. Everything else gets freed in the background. Closing it again does nothing.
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
        public boolean uploadStaged() {
            return this.texture.uploadStaged();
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
