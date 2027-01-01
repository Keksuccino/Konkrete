package de.keksuccino.persephone.event.client;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class EffectTrackerTest {

    private final List<String> log = new ArrayList<>();
    private final List<MobEffectInstance> gained = new ArrayList<>();
    private final Map<Holder<MobEffect>, MobEffectInstance> effects = new HashMap<>();
    private Object session = "first";
    private final EffectTracker tracker = new EffectTracker(effect -> {
        this.log.add("+" + effect.getEffect().getRegisteredName());
        this.gained.add(effect);
    }, effect -> this.log.add("-" + effect.getEffect().getRegisteredName() + " " + effect.getDuration()));

    @BeforeAll
    static void loadRegistries() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private void assertChanges(String... expected) {
        this.tracker.update(this.session, this.effects);
        assertEquals(List.of(expected), this.log);
        this.log.clear();
    }

    private void add(Holder<MobEffect> effect, int duration, int amplifier) {
        this.effects.put(effect, new MobEffectInstance(effect, duration, amplifier));
    }

    @Test
    void onlyNewAndMissingEffectsCount() {
        this.assertChanges();
        this.add(MobEffects.SPEED, 600, 0);
        this.assertChanges("+minecraft:speed");
        // Stronger and longer
        this.add(MobEffects.SPEED, 900, 1);
        this.assertChanges();
        this.effects.remove(MobEffects.SPEED);
        this.add(MobEffects.POISON, 100, 0);
        this.assertChanges("-minecraft:speed 900", "+minecraft:poison");
        this.assertChanges();
    }

    @Test
    void dataIsACopy() {
        this.assertChanges();
        this.add(MobEffects.SPEED, 600, 0);
        this.assertChanges("+minecraft:speed");
        this.effects.get(MobEffects.SPEED).tickClient();
        assertEquals(600, this.gained.getFirst().getDuration());
    }

    @Test
    void effectsFromBeforeJoiningAreNotNew() {
        this.add(MobEffects.SPEED, 600, 0);
        this.assertChanges();
        this.tracker.update(null, null);
        this.session = "second";
        this.add(MobEffects.POISON, 100, 0);
        this.assertChanges();
        // Leaving is no reason to lose them
        this.effects.clear();
        this.session = "third";
        this.assertChanges();
    }

    @Test
    void waitsUntilTheServerSentAllOfThem() {
        this.add(MobEffects.SPEED, 600, 0);
        this.assertChanges();
        // Changing the dimension
        this.tracker.update(this.session, null);
        this.assertChanges();
        // Dying
        this.tracker.update(this.session, null);
        this.effects.clear();
        this.assertChanges("-minecraft:speed 600");
    }

}
