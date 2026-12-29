package de.keksuccino.persephone.rendering.icon;

import net.minecraft.util.Util;
import org.jetbrains.annotations.NotNull;
import java.util.Objects;
import java.util.function.LongSupplier;

/**
 * A short animation, for example for the icon of a button when the mouse moves over it. {@link IconAnimations} has some that are ready to use.
 *
 * <pre>{@code
 * private final IconAnimation.Player animation = IconAnimations.WIGGLE.createPlayer();
 *
 * if (startedHovering) this.animation.start();
 * MaterialIcons.SETTINGS.render(graphics, x, y, 16, 16, color, this.animation.getTransform());
 * }</pre>
 *
 * <p>It isn't limited to icons. {@link IconTransform#applyTo} animates everything that can get drawn.</p>
 */
public final class IconAnimation {

    private final float durationMillis;
    private final Curve curve;

    /**
     * Creates an own animation. {@link IconAnimations} already has some for the most common cases.
     *
     * @param durationMillis how long it takes to play the animation once, in milliseconds. At least 1.
     * @param curve how the icon looks at every moment of the animation, see {@link Curve#at(float)}
     */
    public IconAnimation(float durationMillis, @NotNull Curve curve) {
        this.durationMillis = Math.max(1.0F, durationMillis);
        this.curve = Objects.requireNonNull(curve);
    }

    public float getDurationMillis() {
        return this.durationMillis;
    }

    /**
     * Returns {@link IconTransform#NONE} before the animation starts and after it ended.
     */
    @NotNull
    public IconTransform getTransform(float elapsedMillis) {
        if (!(elapsedMillis >= 0.0F) || (elapsedMillis >= this.durationMillis)) return IconTransform.NONE;
        return this.curve.at(elapsedMillis / this.durationMillis);
    }

    @NotNull
    public IconAnimation withDuration(float durationMillis) {
        return new IconAnimation(durationMillis, this.curve);
    }

    /**
     * Plays the animation backwards.
     */
    @NotNull
    public IconAnimation reversed() {
        return new IconAnimation(this.durationMillis, progress -> this.curve.at(1.0F - progress));
    }

    /**
     * Plays both animations at the same time. The result ends together with the longer one.
     */
    @NotNull
    public IconAnimation with(@NotNull IconAnimation other) {
        float duration = Math.max(this.durationMillis, other.durationMillis);
        return new IconAnimation(duration, progress -> this.getTransform(progress * duration).with(other.getTransform(progress * duration)));
    }

    /**
     * Plays the other animation right after this one.
     */
    @NotNull
    public IconAnimation then(@NotNull IconAnimation next) {
        float duration = this.durationMillis + next.durationMillis;
        return new IconAnimation(duration, progress -> {
            float elapsed = progress * duration;
            return (elapsed < this.durationMillis) ? this.getTransform(elapsed) : next.getTransform(elapsed - this.durationMillis);
        });
    }

    /**
     * Creates a player that isn't running yet. Everything that gets animated needs its own one.
     */
    @NotNull
    public Player createPlayer() {
        return this.createPlayer(Util::getMillis);
    }

    @NotNull
    Player createPlayer(@NotNull LongSupplier clock) {
        return new Player(this, clock);
    }

    @FunctionalInterface
    public interface Curve {

        /**
         * How the icon looks at one moment of the animation.
         *
         * <p>The curve should end with the normal look, because the icon goes back to it as soon as the time is over. If the curve ends with anything else, the icon jumps. To let an icon disappear,
         * stop drawing it when {@link Player#isRunning()} is false.</p>
         *
         * @param progress from 0 at the start to 1 at the end of the animation
         */
        @NotNull
        IconTransform at(float progress);

    }

    /**
     * Plays an animation once or multiple times.
     */
    public static final class Player {

        private final IconAnimation animation;
        private final LongSupplier clock;
        private boolean started = false;
        private long startMillis = 0L;
        private int repeats = 1;
        private float delayMillis = 0.0F;

        private Player(@NotNull IconAnimation animation, @NotNull LongSupplier clock) {
            this.animation = animation;
            this.clock = clock;
        }

        /**
         * Starts from the beginning, also if the animation already runs.
         */
        public void start() {
            this.started = true;
            this.startMillis = this.clock.getAsLong();
        }

        /**
         * Goes back to the normal look right away.
         */
        public void stop() {
            this.started = false;
        }

        /**
         * Defines how often the animation plays after {@link #start()}. By default, it plays once.
         *
         * @param repeats 0 to repeat it until {@link #stop()}
         * @param delayMillis the pause between two of them
         */
        @NotNull
        public Player repeat(int repeats, float delayMillis) {
            this.repeats = Math.max(0, repeats);
            this.delayMillis = Math.max(0.0F, delayMillis);
            return this;
        }

        /**
         * Also true during the pause between two repeats.
         */
        public boolean isRunning() {
            if (!this.started) return false;
            if (this.repeats == 0) return true;
            float cycleMillis = this.animation.durationMillis + this.delayMillis;
            return this.getElapsedMillis() < (((this.repeats - 1) * cycleMillis) + this.animation.durationMillis);
        }

        /**
         * Returns {@link IconTransform#NONE} while the animation doesn't run.
         */
        @NotNull
        public IconTransform getTransform() {
            if (!this.isRunning()) return IconTransform.NONE;
            float cycleMillis = this.animation.durationMillis + this.delayMillis;
            return this.animation.getTransform(this.getElapsedMillis() % cycleMillis);
        }

        private float getElapsedMillis() {
            return this.clock.getAsLong() - this.startMillis;
        }

        @NotNull
        public IconAnimation getAnimation() {
            return this.animation;
        }

    }

}
