package de.keksuccino.persephone.event.client;

import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Finds out which status effects the player gets and loses, by comparing them. Only looking at the packets isn't enough, because the server sends all effects again after joining and changing the dimension, and doesn't send anything about
 * the ones that are gone after dying.
 */
final class EffectTracker {

    private final Consumer<MobEffectInstance> gained;
    private final Consumer<MobEffectInstance> lost;
    @Nullable
    private Object session;
    /** NULL until the effects of the session are known. */
    @Nullable
    private Map<Holder<MobEffect>, MobEffectInstance> effects;

    /**
     * Both get copies that never change.
     */
    EffectTracker(@NotNull Consumer<MobEffectInstance> gained, @NotNull Consumer<MobEffectInstance> lost) {
        this.gained = gained;
        this.lost = lost;
    }

    /**
     * Has to get called every time the effects could have changed. The first ones of a session are no change.
     *
     * @param currentSession A different object after every join, and NULL if the player is in no world.
     * @param currentEffects NULL if the server didn't send all of them yet.
     */
    void update(@Nullable Object currentSession, @Nullable Map<Holder<MobEffect>, MobEffectInstance> currentEffects) {
        if (currentSession != this.session) {
            this.session = currentSession;
            this.effects = null;
        }
        if ((currentSession == null) || (currentEffects == null)) return;
        Map<Holder<MobEffect>, MobEffectInstance> oldEffects = this.effects;
        // Mostly the same objects, so this is fast enough for every tick
        if (currentEffects.equals(oldEffects)) return;
        this.effects = new HashMap<>(currentEffects);
        if (oldEffects == null) return;
        List<MobEffectInstance> lostEffects = findMissing(oldEffects, currentEffects);
        List<MobEffectInstance> gainedEffects = findMissing(currentEffects, oldEffects);
        // Not earlier, because listeners can change everything, also the effects
        lostEffects.forEach(this.lost);
        gainedEffects.forEach(this.gained);
    }

    @NotNull
    private static List<MobEffectInstance> findMissing(@NotNull Map<Holder<MobEffect>, MobEffectInstance> effects, @NotNull Map<Holder<MobEffect>, MobEffectInstance> others) {
        List<MobEffectInstance> missing = new ArrayList<>();
        effects.forEach((effect, instance) -> {
            if (!others.containsKey(effect)) missing.add(new MobEffectInstance(instance));
        });
        return missing;
    }

}
