package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.audio.MusicTrack;
import de.keksuccino.persephone.event.EventType;
import de.keksuccino.persephone.lifecycle.ClientHooks;
import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinMusicManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayDeque;
import java.util.Objects;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * The source of the music events of {@link AudioEvents}. Looks after every tick if Minecraft plays another track than before, because that can change in a lot of ways: the game starts and stops music, servers and mods can stop it,
 * and restarting the sound engine does that too.
 */
final class MusicWatcher {

    private final Function<SoundInstance, CompletableFuture<MusicTrack>> loader;
    /** Events whose track still gets loaded. They wait for each other, so they always happen in the right order. */
    private final Queue<PendingEvent> pendingEvents = new ArrayDeque<>();
    private boolean started = false;
    @Nullable
    private SoundInstance music;
    /** Only NULL if there is no music. */
    @Nullable
    private CompletableFuture<MusicTrack> track;

    /**
     * @param loader Must never return a future that fails.
     */
    MusicWatcher(@NotNull Function<SoundInstance, CompletableFuture<MusicTrack>> loader) {
        this.loader = Objects.requireNonNull(loader);
    }

    /**
     * @return Stops it again.
     */
    @NotNull
    static Runnable start() {
        MusicWatcher watcher = new MusicWatcher(music -> MusicTrack.load(music.getSound()));
        return ClientHooks.TICK_END.register(() -> watcher.update(findMusic()))::remove;
    }

    @Nullable
    private static SoundInstance findMusic() {
        Minecraft minecraft = Minecraft.getInstance();
        SoundInstance music = ((AccessorMixinMusicManager) minecraft.getMusicManager()).get_currentMusic_Persephone();
        // The music manager keeps a finished track until the place of the player has music again, so only the sound engine knows if it still plays
        return ((music != null) && minecraft.getSoundManager().isActive(music)) ? music : null;
    }

    /**
     * Has to get called after every tick. The first call only remembers the music that already plays.
     *
     * @param currentMusic Every track needs its own object, also if the same one plays twice in a row. NULL if there is no music.
     */
    void update(@Nullable SoundInstance currentMusic) {
        boolean first = !this.started;
        this.started = true;
        if (currentMusic != this.music) {
            CompletableFuture<MusicTrack> previousTrack = this.track;
            this.music = currentMusic;
            this.track = (currentMusic != null) ? this.loader.apply(currentMusic) : null;
            if (!first && (previousTrack != null)) this.pendingEvents.add(new PendingEvent(AudioEvents.MUSIC_STOPPED, previousTrack));
            if (!first && (this.track != null)) this.pendingEvents.add(new PendingEvent(AudioEvents.MUSIC_STARTED, this.track));
        }
        while (!this.pendingEvents.isEmpty() && this.pendingEvents.element().track().isDone()) {
            PendingEvent pending = this.pendingEvents.remove();
            pending.event().fire(pending.track().join());
        }
    }

    private record PendingEvent(@NotNull EventType<MusicTrack> event, @NotNull CompletableFuture<MusicTrack> track) {
    }

}
