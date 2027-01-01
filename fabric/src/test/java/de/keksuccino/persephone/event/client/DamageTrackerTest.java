package de.keksuccino.persephone.event.client;

import net.minecraft.core.Holder;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class DamageTrackerTest {

    private static final DamageSource ZOMBIE = source("zombie");
    private static final DamageSource ARROW = source("arrow");

    private final List<String> log = new ArrayList<>();
    private final DamageTracker tracker = new DamageTracker(damage -> this.log.add(damage.amount() + " " + ((damage.source() != null) ? damage.source().getMsgId() : "unknown") + (damage.fatal() ? " fatal" : "")));
    private Object player = new Object();

    private static DamageSource source(String name) {
        return new DamageSource(Holder.direct(new DamageType(name, 0.0F)));
    }

    private DamageTracker.Vitals vitals(float health, float absorption, float maxHealth) {
        return new DamageTracker.Vitals(this.player, health, absorption, maxHealth);
    }

    private void hit(float health, float absorption, DamageSource source) {
        this.tracker.onHit(this.vitals(health, absorption, 20.0F), source);
    }

    private void tick(float health, float absorption, String... expected) {
        this.tick(this.vitals(health, absorption, 20.0F), expected);
    }

    private void tick(DamageTracker.Vitals vitals, String... expected) {
        this.tracker.onTick(vitals);
        assertEquals(List.of(expected), this.log);
        this.log.clear();
    }

    @Test
    void healthArrivesAfterTheHit() {
        this.tick(20.0F, 0.0F);
        this.hit(20.0F, 0.0F, ZOMBIE);
        this.tick(20.0F, 0.0F);
        this.tick(17.0F, 0.0F, "3.0 zombie");
        this.tick(17.0F, 0.0F);
        this.tick(18.0F, 0.0F);
    }

    @Test
    void hitsInTheSameTickStaySeparate() {
        this.tick(20.0F, 0.0F);
        this.hit(20.0F, 0.0F, ZOMBIE);
        this.hit(17.0F, 0.0F, ARROW);
        this.tick(12.0F, 0.0F, "3.0 zombie", "5.0 arrow");
    }

    @Test
    void hitThatTakesNothingIsNoDamage() {
        this.tick(20.0F, 0.0F);
        this.hit(20.0F, 0.0F, ZOMBIE);
        for (int i = 0; i < DamageTracker.MAX_WAITING_TICKS * 2; i++) this.tick(20.0F, 0.0F);
    }

    @Test
    void absorptionHeartsCountAndArriveLater() {
        this.tick(20.0F, 4.0F);
        this.hit(20.0F, 4.0F, ZOMBIE);
        this.tick(14.0F, 4.0F);
        this.tick(14.0F, 0.0F, "10.0 zombie");
    }

    @Test
    void absorptionHeartsCanTakeTheWholeHit() {
        this.tick(20.0F, 4.0F);
        this.hit(20.0F, 4.0F, ZOMBIE);
        this.tick(20.0F, 4.0F);
        this.tick(20.0F, 1.0F, "3.0 zombie");
        // The effect ends
        this.tick(20.0F, 0.0F);
    }

    @Test
    void lossWithoutHitNeedsSomeTime() {
        this.tick(20.0F, 0.0F);
        for (int i = 1; i < DamageTracker.MAX_WAITING_TICKS; i++) this.tick(18.0F, 0.0F);
        this.tick(18.0F, 0.0F, "2.0 unknown");
        this.tick(18.0F, 0.0F);
    }

    @Test
    void lowerMaximumIsNoDamage() {
        this.tick(this.vitals(30.0F, 0.0F, 30.0F));
        this.tick(this.vitals(20.0F, 0.0F, 30.0F));
        for (int i = 0; i < DamageTracker.MAX_WAITING_TICKS; i++) this.tick(this.vitals(20.0F, 0.0F, 20.0F));
    }

    @Test
    void deathTakesEverythingThatIsLeftOnlyOnce() {
        this.tick(7.0F, 2.0F);
        this.hit(7.0F, 2.0F, ZOMBIE);
        this.tracker.onKilled(this.vitals(7.0F, 2.0F, 20.0F));
        // The server sends the new health later
        this.tick(7.0F, 2.0F, "9.0 zombie fatal");
        for (int i = 0; i < DamageTracker.MAX_WAITING_TICKS; i++) this.tick(0.0F, 0.0F);
    }

    @Test
    void healthOfZeroIsFatalWithoutTheMessage() {
        this.tick(5.0F, 0.0F);
        this.hit(5.0F, 0.0F, ZOMBIE);
        this.tick(0.0F, 0.0F, "5.0 zombie fatal");
        this.tracker.onKilled(this.vitals(0.0F, 0.0F, 20.0F));
        this.tick(0.0F, 0.0F);
    }

    @Test
    void startsFromTheBeginningAfterRespawning() {
        this.tick(20.0F, 0.0F);
        this.tracker.onKilled(this.vitals(20.0F, 0.0F, 20.0F));
        this.player = new Object();
        this.tick((DamageTracker.Vitals) null, "20.0 unknown fatal");
        this.tick(20.0F, 0.0F);
        this.hit(20.0F, 0.0F, ARROW);
        this.tick(19.0F, 0.0F, "1.0 arrow");
    }

    @Test
    void healthOfANewPlayerObjectIsNoLoss() {
        this.tick(20.0F, 0.0F);
        this.player = new Object();
        for (int i = 0; i < DamageTracker.MAX_WAITING_TICKS * 2; i++) this.tick(12.0F, 0.0F);
    }

}
