package de.keksuccino.persephone.event.client;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.damagesource.DamageSource;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.function.Consumer;

/**
 * Finds out how much health every hit took from the player. The server never sends that in one piece:
 *
 * <ol>
 *     <li>It tells that something hit the player, and what it was, but not how strong it was. It leaves that out for some hits, like a stronger one right after another one.</li>
 *     <li>If the hit killed the player, it tells that next.</li>
 *     <li>At the end of its tick, it sends the new health. It never does that if the player already respawned.</li>
 *     <li>In its next tick, it sends the new absorption hearts, and also the maximum health if that changed.</li>
 * </ol>
 */
final class DamageTracker {

    /** How long everything that belongs to a hit can take to arrive. Long enough for servers that only have 5 ticks per second. */
    static final int MAX_WAITING_TICKS = 5;

    private final Consumer<PlayerEvents.Damage> listener;
    @Nullable
    private Vitals vitals;
    /** From then on, nothing counts anymore until the player respawns, which gives them a new object. */
    private boolean dead = false;
    /** The loss of health that still waits for the rest of its data. */
    @Nullable
    private Hit hit;

    DamageTracker(@NotNull Consumer<PlayerEvents.Damage> listener) {
        this.listener = listener;
    }

    /**
     * Has to get called after every tick in which the game isn't paused.
     *
     * @param currentVitals NULL if nobody knows them right now, see {@link Vitals#of}.
     */
    void onTick(@Nullable Vitals currentVitals) {
        this.update(currentVitals);
        Hit current = this.hit;
        if (current == null) return;
        current.waitedTicks++;
        if (current.isComplete() || (current.waitedTicks >= MAX_WAITING_TICKS)) this.finishHit();
    }

    /**
     * Has to get called when the server tells that something hit the player.
     */
    void onHit(@Nullable Vitals currentVitals, @NotNull DamageSource source) {
        // Everything that arrived until now belongs to the hit before this one
        this.update(currentVitals);
        this.finishHit();
        if ((currentVitals != null) && !this.dead) this.hit = new Hit(source, currentVitals.absorption() > 0.0F);
    }

    /**
     * Has to get called when the server tells that the player died, which takes everything that they had left.
     */
    void onKilled(@Nullable Vitals currentVitals) {
        this.update(currentVitals);
        if ((currentVitals == null) || this.dead) return;
        Hit current = (this.hit != null) ? this.hit : new Hit(null, false);
        this.hit = null;
        this.dead = true;
        float amount = current.lostHealth + current.lostAbsorption + currentVitals.health() + currentVitals.absorption();
        if (amount > 0.0F) this.listener.accept(new PlayerEvents.Damage(amount, current.source, true));
    }

    private void update(@Nullable Vitals currentVitals) {
        Vitals oldVitals = this.vitals;
        this.vitals = currentVitals;
        if ((currentVitals == null) || (oldVitals == null) || (currentVitals.player() != oldVitals.player())) {
            this.hit = null;
            this.dead = false;
            return;
        }
        if (this.dead) return;
        float lostHealth = Math.max(oldVitals.health() - currentVitals.health(), 0.0F);
        if ((this.hit == null) && (lostHealth > 0.0F)) this.hit = new Hit(null, false);
        if (this.hit == null) return;
        this.hit.lostHealth += lostHealth;
        // Absorption hearts also disappear when their effect ends
        if (this.hit.source != null) this.hit.lostAbsorption += Math.max(oldVitals.absorption() - currentVitals.absorption(), 0.0F);
    }

    private void finishHit() {
        Hit finished = this.hit;
        Vitals current = this.vitals;
        this.hit = null;
        if ((finished == null) || (current == null)) return;
        float amount = finished.lostHealth + finished.lostAbsorption;
        // Not every hit hurts, for example if the player has a strong resistance effect
        if (amount <= 0.0F) return;
        // Someone who loses health and still has all hearts only got a lower maximum, for example because Health Boost ended
        if ((finished.source == null) && (current.health() >= current.maxHealth())) return;
        boolean fatal = current.health() <= 0.0F;
        if (fatal) this.dead = true;
        this.listener.accept(new PlayerEvents.Damage(amount, finished.source, fatal));
    }

    /**
     * @param player The object of the player that the values belong to. They get a new one when they respawn or change the dimension.
     */
    record Vitals(@NotNull Object player, float health, float absorption, float maxHealth) {

        /**
         * @return NULL if there is no player, or if the server didn't send the health of this object yet.
         */
        @Nullable
        static Vitals of(@Nullable LocalPlayer player) {
            if ((player == null) || !PlayerPackets.knowsHealth(player)) return null;
            return new Vitals(player, player.getHealth(), player.getAbsorptionAmount(), player.getMaxHealth());
        }

    }

    private static final class Hit {

        /** NULL if the server didn't tell what it was. */
        @Nullable
        private final DamageSource source;
        private final boolean hadAbsorption;
        private float lostHealth = 0.0F;
        private float lostAbsorption = 0.0F;
        private int waitedTicks = 0;

        private Hit(@Nullable DamageSource source, boolean hadAbsorption) {
            this.source = source;
            this.hadAbsorption = hadAbsorption;
        }

        /**
         * Absorption hearts always go first, and arrive last. Without a source, only waiting can tell if it really was damage.
         */
        private boolean isComplete() {
            if (this.source == null) return false;
            return (this.hadAbsorption ? this.lostAbsorption : this.lostHealth) > 0.0F;
        }

    }

}
