package de.keksuccino.persephone.debug.video;

import de.keksuccino.persephone.file.FileUtils;
import de.keksuccino.persephone.math.MathUtils;
import de.keksuccino.persephone.media.video.container.Attachment;
import de.keksuccino.persephone.media.video.container.AudioTrackInfo;
import de.keksuccino.persephone.media.video.container.ColorInfo;
import de.keksuccino.persephone.media.video.container.SubtitleTrackInfo;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import de.keksuccino.persephone.media.video.container.TrackType;
import de.keksuccino.persephone.media.video.container.VideoTrackInfo;
import de.keksuccino.persephone.media.video.player.TrackNames;
import de.keksuccino.persephone.media.video.player.VideoPlayer;
import de.keksuccino.persephone.media.video.player.VideoPlayers;
import de.keksuccino.persephone.media.video.player.loop.LoopMemory;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Lists everything that is known about the video of a session, one line per value.
 */
final class VideoReport {

    private static final String KEY = "persephone.debug.video.";
    private static final double NANOS_PER_MILLI = 1.0E6D;
    private static final double NANOS_PER_SECOND = 1.0E9D;

    private final List<Component> lines = new ArrayList<>();

    private VideoReport() {
    }

    @NotNull
    static List<Component> create(@NotNull VideoDebugSession session) {
        VideoPlayer player = session.getPlayer();
        if (player == null) return List.of(Component.translatable(KEY + "no_video"));
        VideoReport report = new VideoReport();
        report.addPlayback(session.getName(), player);
        VideoTrackInfo video = player.getVideoTrackInfo();
        if (video != null) report.addVideo(video, player);
        report.addTracks(player);
        if (session.getFileDetails() != null) report.addFile(session.getFileDetails());
        return report.lines;
    }

    private void addPlayback(@NotNull Component name, @NotNull VideoPlayer player) {
        this.lines.add(name.copy().withStyle(ChatFormatting.YELLOW));
        this.lines.add(VideoTexts.line("state", VideoTexts.getState(player.getState())));
        this.addProblem(player.getErrorMessage());
        this.addProblem(player.getAudioProblem());
        this.addProblem(player.getSubtitleProblem());
        this.lines.add(VideoTexts.line("duration", (player.getDuration() > 0.0D) ? Component.literal(VideoTexts.formatTime(player.getDuration())) : VideoTexts.getNotSpecified()));
        this.lines.add(VideoTexts.line("time", VideoTexts.formatTime(player.getCurrentTime())));
        double pictureTime = player.getPictureTime();
        this.lines.add(VideoTexts.line("picture_time", (pictureTime >= 0.0D) ? Component.literal(VideoTexts.formatTime(pictureTime)) : Component.translatable(KEY + "info.none")));
        this.lines.add(VideoTexts.line("completed_plays", Integer.toString(player.getCompletedPlayCycles())));
        this.lines.add(VideoTexts.line("update_time", milliseconds(VideoPlayers.getUpdateDurationNanos() / NANOS_PER_MILLI)));
        this.lines.add(VideoTexts.line("loop_memory", FileUtils.formatSize(LoopMemory.SHARED.getUsed())));
        this.lines.add(VideoTexts.line("texture", (player.getTextureLocation() != null) ? Component.literal(player.getTextureLocation().toString()) : Component.translatable(KEY + "info.none")));
        this.lines.add(VideoTexts.line("game_fps", Integer.toString(Minecraft.getInstance().getFps())));
    }

    private void addVideo(@NotNull VideoTrackInfo video, @NotNull VideoPlayer player) {
        ColorInfo colors = video.colorInfo();
        this.addHeading("video");
        this.lines.add(VideoTexts.line("codec", video.codec().getDisplayName()));
        this.lines.add(VideoTexts.line("number", Long.toString(video.track().number())));
        this.lines.add(VideoTexts.line("shown_size", formatSize(player.getWidth(), player.getHeight())));
        this.lines.add(VideoTexts.line("stored_size", formatSize(video.width(), video.height())));
        this.lines.add(VideoTexts.line("frame_rate", (player.getFramesPerSecond() > 0.0D) ? Component.literal(MathUtils.formatDecimal(player.getFramesPerSecond(), 3)) : VideoTexts.getNotSpecified()));
        this.lines.add(VideoTexts.line("bits", (colors.bitsPerChannel() > 0) ? Component.literal(Integer.toString(colors.bitsPerChannel())) : VideoTexts.getNotSpecified()));
        // Some files only tell it in their pictures, so without a value here, the video can still be HDR
        boolean knowsHdr = colors.transferCharacteristics() != ColorInfo.UNSPECIFIED;
        this.lines.add(VideoTexts.line("hdr", !knowsHdr ? VideoTexts.getNotSpecified() : (colors.isHdr() ? CommonComponents.GUI_YES : CommonComponents.GUI_NO)));
        this.lines.add(VideoTexts.line("primaries", VideoTexts.getPrimaries(colors.primaries())));
        this.lines.add(VideoTexts.line("transfer", VideoTexts.getTransfer(colors.transferCharacteristics())));
        this.lines.add(VideoTexts.line("matrix", VideoTexts.getMatrix(colors.matrixCoefficients())));
        this.lines.add(VideoTexts.line("range", switch (colors.range()) {
            case 1 -> Component.translatable(KEY + "range.limited");
            case 2 -> Component.translatable(KEY + "range.full");
            case 3 -> Component.translatable(KEY + "range.by_matrix");
            default -> VideoTexts.getNotSpecified();
        }));
        this.lines.add(VideoTexts.line("chroma_position", VideoTexts.getName("chroma_position", colors.chromaPosition())));
        this.lines.add(VideoTexts.line("display_peak", formatBrightness(colors.hdrMetadata().displayPeak())));
        this.lines.add(VideoTexts.line("content_peak", formatBrightness(colors.hdrMetadata().contentPeak())));
    }

    private void addTracks(@NotNull VideoPlayer player) {
        for (TrackInfo track : player.getTracks(TrackType.AUDIO)) {
            this.addTrack("audio_track", track, track.equals(player.getAudioTrack()));
            for (AudioTrackInfo info : player.getAudioTrackInfos()) {
                if (!info.track().equals(track)) continue;
                this.lines.add(VideoTexts.line("sample_rate", MathUtils.formatDecimal(info.sampleRate(), 0) + " Hz"));
                this.lines.add(VideoTexts.line("channels", Integer.toString(info.channels())));
                this.lines.add(VideoTexts.line("codec_delay", milliseconds(info.codecDelayNanos() / NANOS_PER_MILLI)));
                this.lines.add(VideoTexts.line("seek_pre_roll", milliseconds(info.seekPreRollNanos() / NANOS_PER_MILLI)));
            }
        }
        for (TrackInfo track : player.getTracks(TrackType.SUBTITLES)) {
            this.addTrack("subtitle_track", track, track.equals(player.getSubtitleTrack()));
            for (SubtitleTrackInfo info : player.getSubtitleTrackInfos()) {
                if (info.track().equals(track)) this.lines.add(VideoTexts.line("subtitle_format", info.format().getDisplayName()));
            }
        }
    }

    private void addTrack(@NotNull String heading, @NotNull TrackInfo track, boolean selected) {
        this.addHeading(heading);
        this.lines.add(VideoTexts.line("name", TrackNames.get(track)));
        this.lines.add(VideoTexts.line("selected", selected ? CommonComponents.GUI_YES : CommonComponents.GUI_NO));
        this.lines.add(VideoTexts.line("number", Long.toString(track.number())));
        this.lines.add(VideoTexts.line("codec", track.codecName()));
        this.lines.add(VideoTexts.line("language", (track.language() != null) ? Component.literal(track.language()) : VideoTexts.getNotSpecified()));
        List<Component> flags = track.flags().stream().sorted().map(flag -> (Component) VideoTexts.getName("track_flag", flag)).toList();
        this.lines.add(VideoTexts.line("flags", flags.isEmpty() ? Component.translatable(KEY + "info.none") : ComponentUtils.formatList(flags, Component.literal(", "))));
        if (track.problem() != null) this.lines.add(VideoTexts.line("problem", Component.literal(String.valueOf(track.problem().getMessage())).withColor(VideoDebugScreen.ERROR_COLOR)));
    }

    private void addFile(@NotNull VideoDebugSession.FileDetails file) {
        this.addHeading("file");
        this.lines.add(VideoTexts.line("file_size", FileUtils.formatSize(file.size())));
        this.lines.add(VideoTexts.line("start_offset", VideoTexts.formatTime(file.startOffsetNanos() / NANOS_PER_SECOND)));
        this.lines.add(VideoTexts.line("attachments", Integer.toString(file.attachments().size())));
        for (Attachment attachment : file.attachments()) {
            this.lines.add(Component.literal(attachment.name() + " (" + attachment.mimeType() + ", " + FileUtils.formatSize(attachment.size()) + ")"));
        }
    }

    private void addHeading(@NotNull String name) {
        this.lines.add(Component.empty());
        this.lines.add(Component.translatable(KEY + "heading." + name).withStyle(ChatFormatting.YELLOW));
    }

    private void addProblem(@Nullable Component problem) {
        if (problem != null) this.lines.add(problem.copy().withColor(VideoDebugScreen.ERROR_COLOR));
    }

    @NotNull
    private static Component formatSize(int width, int height) {
        return ((width > 0) && (height > 0)) ? Component.literal(width + "x" + height) : VideoTexts.getNotSpecified();
    }

    @NotNull
    private static Component formatBrightness(float nits) {
        return (nits > 0.0F) ? Component.literal(MathUtils.formatDecimal(nits, 1) + " cd/m²") : VideoTexts.getNotSpecified();
    }

    @NotNull
    private static String milliseconds(double milliseconds) {
        return MathUtils.formatDecimal(milliseconds, 3) + " ms";
    }

}
