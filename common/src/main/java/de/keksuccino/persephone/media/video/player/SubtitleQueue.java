package de.keksuccino.persephone.media.video.player;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * The finished subtitles that wait for their moment. Not thread-safe.
 *
 * @param <M> The memory with the pixels of an update.
 */
final class SubtitleQueue<M> {

    private final ArrayDeque<Entry<M>> entries = new ArrayDeque<>();

    void add(@NotNull SubtitleMoment moment, @NotNull SubtitleUpdate update, @Nullable M memory) {
        this.entries.add(new Entry<>(moment, update, memory));
    }

    /**
     * Takes out everything that has to be visible at the moment, in the right order. Every update builds on the ones before, so if one is due, all older ones are needed too. Subtitles from before a seek stay until there are new ones.
     *
     * @param full If there is no memory left for more updates. What waits for a moment from before the last seek has to make space then, because that never comes.
     * @param unused Gets the memory of updates that got replaced completely before anybody could see them.
     */
    @NotNull
    List<Entry<M>> takeDue(@NotNull SubtitleMoment current, boolean full, @NotNull Consumer<M> unused) {
        int due = 0;
        int index = 0;
        for (Entry<M> entry : this.entries) {
            index++;
            if (entry.moment.isDue(current) || (full && (entry.moment.seek() < current.seek()))) due = index;
        }
        List<Entry<M>> result = new ArrayList<>(due);
        for (int i = 0; i < due; i++) {
            Entry<M> entry = this.entries.remove();
            if (entry.update.complete()) {
                discard(result, unused);
                result.clear();
            }
            if (!entry.update.isEmpty()) result.add(entry);
        }
        return result;
    }

    void clear(@NotNull Consumer<M> unused) {
        discard(this.entries, unused);
        this.entries.clear();
    }

    private static <M> void discard(@NotNull Iterable<Entry<M>> entries, @NotNull Consumer<M> unused) {
        for (Entry<M> entry : entries) {
            if (entry.memory != null) unused.accept(entry.memory);
        }
    }

    record Entry<M>(@NotNull SubtitleMoment moment, @NotNull SubtitleUpdate update, @Nullable M memory) {
    }

}
