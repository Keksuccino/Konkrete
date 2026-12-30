package de.keksuccino.persephone.media.video.player;

import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;

/**
 * Remembers how fast every part of the sound in an {@link AudioOutput} is, because a {@link de.keksuccino.persephone.media.audio.TimeStretcher} can make it faster or slower before it gets queued. So this
 * tells which position in the sound of the video belongs to a position in the output. All positions are frames, and start at 0 after the last {@link #clear()}.
 */
final class StretchedQueue {

    /** Parts with the same speed behind each other count as one, so there are rarely more than one or two. */
    private final List<Part> parts = new ArrayList<>();
    private long end;

    void clear() {
        this.parts.clear();
        this.end = 0L;
    }

    /**
     * @param frames How long the new part is in the output.
     * @param speed How many frames of the original sound belong to every frame of it.
     */
    void add(int frames, double speed) {
        if (this.parts.isEmpty() || (this.getLast().speed != speed)) this.parts.add(new Part(this.end, this.getSoundPosition(this.end), speed));
        this.end += frames;
    }

    @NotNull
    private Part getLast() {
        return this.parts.get(this.parts.size() - 1);
    }

    @NotNull
    private Part getPart(long position) {
        for (int i = this.parts.size() - 1; i > 0; i--) {
            if (position >= this.parts.get(i).start) return this.parts.get(i);
        }
        return this.parts.get(0);
    }

    /**
     * The position in the original sound that belongs to a position in the output.
     */
    double getSoundPosition(long position) {
        if (this.parts.isEmpty()) return 0.0D;
        Part part = this.getPart(position);
        return part.soundStart + ((position - part.start) * part.speed);
    }

    /**
     * The end of everything that got queued, as a position in the original sound.
     */
    double getSoundEnd() {
        return this.getSoundPosition(this.end);
    }

    /**
     * The speed of the part at a position in the output, or 1 if nothing got queued yet.
     */
    double getSpeed(long position) {
        return this.parts.isEmpty() ? 1.0D : this.getPart(position).speed;
    }

    /**
     * If everything from this position in the output on has this speed.
     */
    boolean hasOnly(double speed, long position) {
        if (position >= this.end) return true;
        for (int i = this.parts.size() - 1; i >= 0; i--) {
            if (this.parts.get(i).speed != speed) return false;
            if (this.parts.get(i).start <= position) return true;
        }
        return true;
    }

    /**
     * Forgets the parts before this position in the output.
     */
    void removeUntil(long position) {
        while ((this.parts.size() > 1) && (this.parts.get(1).start <= position)) this.parts.remove(0);
    }

    /**
     * @param start Where it starts in the output.
     * @param soundStart Where it starts in the original sound.
     */
    private record Part(long start, double soundStart, double speed) {
    }

}
