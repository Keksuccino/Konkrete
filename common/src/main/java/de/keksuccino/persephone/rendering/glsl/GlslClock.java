package de.keksuccino.persephone.rendering.glsl;

import java.util.concurrent.TimeUnit;

/**
 * The time of a shader. It only goes on while the shader gets rendered.
 */
final class GlslClock {

    /** Longer breaks between two frames mean that the shader wasn't visible or that the game froze, so its time stood still. */
    private static final double MAX_FRAME_SECONDS = 1.5D;
    private static final double NANOS_PER_SECOND = TimeUnit.SECONDS.toNanos(1L);

    private double seconds;
    private float frameSeconds;
    private float frameRate;
    private long lastFrameNanos;
    private boolean started;

    /**
     * Has to get called once per frame.
     *
     * @param speed 1 is the normal speed.
     */
    void update(long nanos, float speed, boolean paused) {
        double realSeconds = this.started ? Math.max(0.0D, (nanos - this.lastFrameNanos) / NANOS_PER_SECOND) : 0.0D;
        if (realSeconds > MAX_FRAME_SECONDS) realSeconds = 0.0D;
        this.started = true;
        this.lastFrameNanos = nanos;
        this.frameRate = (realSeconds > 0.0D) ? (float)(1.0D / realSeconds) : 0.0F;
        this.frameSeconds = paused ? 0.0F : ((float)realSeconds * speed);
        if (!paused) this.seconds += realSeconds * speed;
    }

    /**
     * The next frame continues with the current time, whatever happened in between.
     */
    void stop() {
        this.started = false;
    }

    double getSeconds() {
        return this.seconds;
    }

    void setSeconds(double seconds) {
        this.seconds = seconds;
    }

    /**
     * How much time the last frame took for the shader.
     */
    float getFrameSeconds() {
        return this.frameSeconds;
    }

    /**
     * The real frame rate of the last frame, or 0 if it was the first one.
     */
    float getFrameRate() {
        return this.frameRate;
    }

}
