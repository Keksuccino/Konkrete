package de.keksuccino.persephone.rendering.icon;

import org.joml.Matrix3x2f;
import org.joml.Vector2f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IconAnimationTest {

    private static final float TOLERANCE = 1.0E-3F;

    /** The X position is the progress. */
    private final IconAnimation linear = new IconAnimation(100.0F, progress -> IconTransform.move(progress, 0.0F));
    private long now = 5000L;

    @ParameterizedTest
    @MethodSource("presets")
    void presetsEndWithTheNormalLook(IconAnimation animation) {
        IconTransform end = animation.getTransform(Math.nextDown(animation.getDurationMillis()));
        assertEquals(0.0F, end.x(), 0.01F);
        assertEquals(0.0F, end.y(), 0.01F);
        assertEquals(0.0F, Math.IEEEremainder(end.rotation(), 360.0F), 0.1F);
        assertEquals(1.0F, end.scaleX(), 0.01F);
        assertEquals(1.0F, end.opacity(), 0.01F);
        assertSame(IconTransform.NONE, animation.getTransform(animation.getDurationMillis()));
        assertSame(IconTransform.NONE, animation.getTransform(-1.0F));
    }

    @Test
    void playsOnce() {
        IconAnimation.Player player = this.linear.createPlayer(() -> this.now);
        assertFalse(player.isRunning());
        assertSame(IconTransform.NONE, player.getTransform());
        player.start();
        this.now += 25L;
        assertEquals(0.25F, player.getTransform().x(), TOLERANCE);
        this.now += 75L;
        assertFalse(player.isRunning());
        assertSame(IconTransform.NONE, player.getTransform());
        player.start();
        assertTrue(player.isRunning());
        player.stop();
        assertFalse(player.isRunning());
    }

    @Test
    void repeatsWithPauses() {
        IconAnimation.Player player = this.linear.createPlayer(() -> this.now).repeat(2, 50.0F);
        player.start();
        this.now += 120L;
        assertTrue(player.isRunning());
        assertSame(IconTransform.NONE, player.getTransform());
        this.now += 80L;
        assertEquals(0.5F, player.getTransform().x(), TOLERANCE);
        this.now += 50L;
        assertFalse(player.isRunning(), "there is no pause at the end");
        player.repeat(0, 0.0F);
        this.now += 1_000_030L;
        assertTrue(player.isRunning());
    }

    @Test
    void animationsCanGetCombined() {
        IconAnimation turn = new IconAnimation(50.0F, progress -> IconTransform.rotate(progress * 10.0F));
        IconTransform both = this.linear.with(turn).getTransform(25.0F);
        assertEquals(0.25F, both.x(), TOLERANCE);
        assertEquals(5.0F, both.rotation(), TOLERANCE);
        assertEquals(0.0F, this.linear.with(turn).getTransform(75.0F).rotation(), TOLERANCE);

        IconAnimation sequence = this.linear.then(turn);
        assertEquals(150.0F, sequence.getDurationMillis());
        assertEquals(0.5F, sequence.getTransform(50.0F).x(), TOLERANCE);
        assertEquals(5.0F, sequence.getTransform(125.0F).rotation(), TOLERANCE);

        assertEquals(0.75F, this.linear.reversed().getTransform(25.0F).x(), TOLERANCE);
        assertEquals(0.5F, this.linear.withDuration(200.0F).getTransform(100.0F).x(), TOLERANCE);
    }

    @Test
    void transformsKeepTheCenter() {
        Matrix3x2f pose = new Matrix3x2f();
        new IconTransform(2.0F, 3.0F, 90.0F, 2.0F, 2.0F, 1.0F).applyTo(pose, 10.0F, 20.0F);
        assertEquals(new Vector2f(12.0F, 23.0F), pose.transformPosition(new Vector2f(10.0F, 20.0F)));
        Vector2f right = pose.transformPosition(new Vector2f(11.0F, 20.0F));
        assertEquals(12.0F, right.x, TOLERANCE);
        assertEquals(25.0F, right.y, TOLERANCE);
    }

    /** All of them have to end where the normal look starts, or the icon would jump. */
    private static List<IconAnimation> presets() {
        return List.of(IconAnimations.WIGGLE, IconAnimations.SPIN, IconAnimations.SPIN_ONCE, IconAnimations.SWAY, IconAnimations.HOP, IconAnimations.PULSE, IconAnimations.POP_IN, IconAnimations.SHAKE, IconAnimations.ROTATE);
    }

}
