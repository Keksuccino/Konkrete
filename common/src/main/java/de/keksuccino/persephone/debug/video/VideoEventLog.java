package de.keksuccino.persephone.debug.video;

import de.keksuccino.persephone.media.video.container.Chapter;
import de.keksuccino.persephone.media.video.player.ChapterNames;
import de.keksuccino.persephone.media.video.player.VideoPlayer;
import de.keksuccino.persephone.media.video.player.VideoPlayerListener;
import de.keksuccino.persephone.media.video.player.VideoPlayerState;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/**
 * Remembers everything that a {@link VideoPlayer} tells its listeners, together with the time since the video got opened.
 */
final class VideoEventLog implements VideoPlayerListener {

    private static final int MAX_EVENTS = 200;
    private static final double NANOS_PER_SECOND = 1.0E9D;

    /** The newest one comes first. */
    private final Deque<Component> events = new ArrayDeque<>();
    private long startNanos = System.nanoTime();
    @Nullable
    private VideoPlayer player;
    /** Changes with every event. */
    private int version;

    /**
     * Forgets everything and only listens to this player from now on. Closed players can still have a few events left.
     */
    void start(@NotNull VideoPlayer player) {
        this.player = player;
        player.addListener(this);
        this.clear();
    }

    void clear() {
        this.events.clear();
        this.startNanos = System.nanoTime();
        this.version++;
    }

    @NotNull
    List<Component> getEvents() {
        return List.copyOf(this.events);
    }

    int getVersion() {
        return this.version;
    }

    private void add(@NotNull VideoPlayer source, @NotNull Component event) {
        if (source != this.player) return;
        String time = VideoTexts.formatTime((System.nanoTime() - this.startNanos) / NANOS_PER_SECOND);
        this.events.addFirst(VideoTexts.line(Component.literal(time), event));
        if (this.events.size() > MAX_EVENTS) this.events.removeLast();
        this.version++;
    }

    @Override
    public void onStateChanged(@NotNull VideoPlayer player, @NotNull VideoPlayerState oldState, @NotNull VideoPlayerState newState) {
        this.add(player, VideoTexts.getState(oldState).append(" → ").append(VideoTexts.getState(newState)));
    }

    @Override
    public void onLooped(@NotNull VideoPlayer player, int completedPlayCycles) {
        this.add(player, Component.translatable("persephone.debug.video.events.looped", completedPlayCycles));
    }

    @Override
    public void onEnded(@NotNull VideoPlayer player) {
        this.add(player, Component.translatable("persephone.debug.video.events.ended"));
    }

    @Override
    public void onChapterChanged(@NotNull VideoPlayer player, @Nullable Chapter chapter) {
        this.add(player, (chapter != null) ? Component.translatable("persephone.debug.video.events.chapter", ChapterNames.get(chapter)) : Component.translatable("persephone.debug.video.events.no_chapter"));
    }

    @Override
    public void onFailed(@NotNull VideoPlayer player, @NotNull Exception error) {
        this.add(player, Component.translatable("persephone.debug.video.events.failed", error.toString()));
    }

}
