package de.keksuccino.persephone.debug.video;

import de.keksuccino.persephone.config.options.NumberRange;
import de.keksuccino.persephone.math.MathUtils;
import de.keksuccino.persephone.media.video.VideoCodec;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import de.keksuccino.persephone.media.video.container.TrackType;
import de.keksuccino.persephone.media.video.player.VideoPlayer;
import de.keksuccino.persephone.media.video.player.VideoScaling;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * How the video plays, sounds and gets shown.
 */
final class PlaybackTab extends VideoDebugTab {

    private static final NumberRange<Double> SPEED_RANGE = new NumberRange<>(VideoPlayer.MIN_SPEED, VideoPlayer.MAX_SPEED, 0.05D);
    private static final NumberRange<Double> PERCENT_RANGE = new NumberRange<>(0.0D, 100.0D, 1.0D);
    /** Every number of bits needs other code. VP8 only has 8. */
    private static final int[] WARM_UP_BITS = {8, 10};

    private final Runnable onlyVideo;
    @Nullable
    private CycleButton<Optional<TrackInfo>> audioButton;

    /**
     * @param onlyVideo Hides everything except for the video.
     */
    PlaybackTab(@NotNull VideoDebugSession session, int width, @NotNull Runnable onlyVideo) {
        super("playback", session, width);
        this.onlyVideo = onlyVideo;
    }

    @Override
    protected void build() {
        VideoPlayer player = this.session.getPlayer();
        this.audioButton = null;
        if (player != null) {
            this.addRow(this.createButton("playback.only_video", this.onlyVideo), this.createButton("playback.reopen", this.session::reopen));
            this.audioButton = this.addTrackChoice("playback.audio_track", TrackType.AUDIO, player, player.getAudioTrack(), player::setAudioTrack);
            if (player.getAudioProblem() != null) this.addText(player.getAudioProblem().copy().withColor(VideoDebugScreen.ERROR_COLOR));
        }
        this.addToggle("playback.looping", this.session.looping, value -> this.change(() -> this.session.looping = value));
        this.addSlider("playback.speed", SPEED_RANGE, this.session.speed, value -> Component.literal(MathUtils.formatDecimal(value, 2) + "x"), value -> this.change(() -> this.session.speed = value));
        this.addToggle("playback.preserving_pitch", this.session.preservingPitch, value -> this.change(() -> this.session.preservingPitch = value));
        this.addSlider("playback.volume", PERCENT_RANGE, this.session.volume * 100.0D, PlaybackTab::formatPercent, value -> this.change(() -> this.session.volume = (float) (value / 100.0D)));
        this.addToggle("playback.muted", this.session.muted, value -> this.change(() -> this.session.muted = value));
        this.addChoice("playback.sound_source", Arrays.asList(SoundSource.values()), this.session.soundSource, source -> Component.translatable("soundCategory." + source.getName()), value -> this.change(() -> this.session.soundSource = value));
        this.addToggle("playback.pause_with_game", this.session.pausingWithGame, value -> this.change(() -> this.session.pausingWithGame = value));
        this.addChoice("playback.scaling", List.of(VideoScaling.values()), this.session.scaling, value -> VideoTexts.getName("playback.scaling", value), value -> this.session.scaling = value);
        this.addSlider("playback.opacity", PERCENT_RANGE, this.session.opacity * 100.0D, PlaybackTab::formatPercent, value -> this.session.opacity = (float) (value / 100.0D));
        this.addRow(this.createButton("playback.warm_up", PlaybackTab::warmUp));
    }

    private void change(@NotNull Runnable change) {
        change.run();
        this.session.applySettings();
    }

    @NotNull
    private static Component formatPercent(double value) {
        return Component.translatable("persephone.config.percentage", MathUtils.formatDecimal(value, 0));
    }

    private static void warmUp() {
        for (int bits : WARM_UP_BITS) {
            for (VideoCodec codec : VideoCodec.values()) {
                if ((bits == 8) || (codec != VideoCodec.VP8)) VideoPlayer.warmUp(codec, bits);
            }
        }
    }

    @Override
    @NotNull
    protected Object getContentKey() {
        VideoPlayer player = this.session.getPlayer();
        // The player and its lists stay the same until something really changes
        return (player != null) ? Arrays.asList(player, player.isLoaded(), player.getAudioProblem()) : List.of();
    }

    @Override
    protected void update() {
        VideoPlayer player = this.session.getPlayer();
        if ((player != null) && (this.audioButton != null)) updateChoice(this.audioButton, player.getAudioTrack());
    }

}
