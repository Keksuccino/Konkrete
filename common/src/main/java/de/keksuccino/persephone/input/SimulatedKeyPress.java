package de.keksuccino.persephone.input;

import de.keksuccino.persephone.lifecycle.ClientHook;
import de.keksuccino.persephone.lifecycle.ClientHooks;
import org.jetbrains.annotations.NotNull;
import java.util.function.LongSupplier;

/**
 * A keybind that gets held by code instead of the user, see {@link KeyMappings#press(net.minecraft.client.KeyMapping, java.time.Duration)}.
 */
public final class SimulatedKeyPress {

    private final KeyPressTarget target;
    private final long durationNanos;
    private final LongSupplier nanoClock;
    private final ClientHook.Listener[] tickListeners = new ClientHook.Listener[2];
    private long startNanos;
    private boolean pressed;
    private boolean sawTickStart;

    SimulatedKeyPress(@NotNull KeyPressTarget target, long durationNanos, @NotNull LongSupplier nanoClock) {
        this.target = target;
        this.durationNanos = durationNanos;
        this.nanoClock = nanoClock;
    }

    public boolean isPressed() {
        return this.pressed;
    }

    /**
     * Releases the keybind early. Does nothing if it's already released.
     */
    public void release() {
        if (!this.pressed) return;
        this.pressed = false;
        for (ClientHook.Listener listener : this.tickListeners) {
            listener.remove();
        }
        this.target.release();
    }

    void start() {
        this.startNanos = this.nanoClock.getAsLong();
        this.pressed = true;
        // Comes before the press, so whatever reacts to it can already release the keybind
        this.tickListeners[0] = ClientHooks.TICK_START.register(this::onTickStart);
        this.tickListeners[1] = ClientHooks.TICK_END.register(this::onTickEnd);
        this.target.press();
    }

    private void onTickStart() {
        this.sawTickStart = true;
        if (this.pressed && (this.durationNanos > 0L)) this.target.hold();
    }

    // The game reads the keybinds in the middle of a tick. If the press started later in the same tick, the game only notices it in the next one, so it has to last for at least one full tick.
    private void onTickEnd() {
        if (this.sawTickStart && ((this.nanoClock.getAsLong() - this.startNanos) >= this.durationNanos)) this.release();
    }

}
