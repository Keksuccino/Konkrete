package de.keksuccino.persephone.player;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MovementSamplerTest {

    private final MovementSampler sampler = new MovementSampler();

    @Test
    void movementIsTheDifferenceToTheLastSample() {
        this.sampler.sample("player", 100.0D, 64.0D, -50.0D, 10.0F, 90.0F);
        this.sampler.sample("player", 100.5D, 63.0D, -50.0D, -10.0F, 95.0F);
        this.assertMovement(0.5D, -1.0D, 0.0D, -20.0F, 5.0F);

        this.sampler.sample("player", 100.5D, 63.0D, -50.0D, -10.0F, 95.0F);
        this.assertMovement(0.0D, 0.0D, 0.0D, 0.0F, 0.0F);
    }

    @Test
    void firstSampleIsNoMovement() {
        this.sampler.sample("player", 100.0D, 64.0D, -50.0D, 10.0F, 90.0F);
        this.assertMovement(0.0D, 0.0D, 0.0D, 0.0F, 0.0F);

        this.sampler.sample("horse", 200.0D, 64.0D, -50.0D, 10.0F, 90.0F);
        this.assertMovement(0.0D, 0.0D, 0.0D, 0.0F, 0.0F);

        this.sampler.reset();
        this.sampler.sample("horse", 300.0D, 64.0D, -50.0D, 10.0F, 90.0F);
        this.assertMovement(0.0D, 0.0D, 0.0D, 0.0F, 0.0F);
    }

    @Test
    void yawTakesTheShortWay() {
        this.sampler.sample("player", 0.0D, 0.0D, 0.0D, 0.0F, 725.0F);
        this.sampler.sample("player", 0.0D, 0.0D, 0.0D, 0.0F, -5.0F);

        this.assertMovement(0.0D, 0.0D, 0.0D, 0.0F, -10.0F);
    }

    private void assertMovement(double x, double y, double z, float pitch, float yaw) {
        assertEquals(x, this.sampler.deltaX, 1.0E-6D);
        assertEquals(y, this.sampler.deltaY, 1.0E-6D);
        assertEquals(z, this.sampler.deltaZ, 1.0E-6D);
        assertEquals(pitch, this.sampler.deltaPitch, 1.0E-4F);
        assertEquals(yaw, this.sampler.deltaYaw, 1.0E-4F);
    }

}
