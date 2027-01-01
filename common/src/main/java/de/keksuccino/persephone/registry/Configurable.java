package de.keksuccino.persephone.registry;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.threading.MainThread;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import java.util.List;
import java.util.Objects;

/**
 * Something that people pick from a list, configure with its parameters, and that Persephone then runs for them, like a {@link de.keksuccino.persephone.placeholder.Placeholder} or a
 * {@link de.keksuccino.persephone.condition.Condition}. This class only knows where and in which threads it works, everything else is up to the kind of it.
 */
public abstract class Configurable implements Describable {

    private static final Logger LOGGER = LogManager.getLogger();

    protected final String id;
    private final String kind;
    private volatile boolean skipReported = false;

    /**
     * @param kind What this is, for the log, for example {@code placeholder}.
     * @param id See {@link #getIdentifier()}.
     */
    protected Configurable(@NotNull String kind, @NotNull String id) {
        this.kind = Objects.requireNonNull(kind);
        this.id = Objects.requireNonNull(id);
    }

    @Override
    @NotNull
    public String getIdentifier() {
        return this.id;
    }

    // ---------------------------------------- Places ----------------------------------------

    /**
     * Where this works. Outside of these places, it does nothing useful, for example because there is no value yet. This only informs the user and never stops it from running.
     *
     * @return At least one place, and always the same ones.
     */
    @NotNull
    public abstract List<Availability> getAvailability();

    /**
     * If this works where the game is right now. Always false on dedicated servers if it is {@linkplain #isClientOnly() only for the client}. Only for the main thread.
     */
    public final boolean isAvailable() {
        return !this.isOnWrongSide() && Availability.isAnyCurrent(this.getAvailability());
    }

    // ---------------------------------------- Threads and Sides ----------------------------------------

    /**
     * If this works in every thread, which is true by default. <b>Return false if it reads anything from the world, the player, entities or screens</b>, because that is only safe in the main thread.
     * It gets skipped in all other threads then.
     *
     * <p>The main thread is the render thread of the client, or the server thread of a dedicated server, see {@link MainThread}.</p>
     */
    public boolean canRunAsync() {
        return true;
    }

    /**
     * Return true if this only works on the client, so dedicated servers skip it.<br>
     * Classes of the client crash dedicated servers as soon as they get loaded, so it's better to never register such a thing there.
     */
    public boolean isClientOnly() {
        return false;
    }

    /**
     * Reports the first time this can't run, which can show an error to the user. So never call this only to find out if it works.
     *
     * @return If this can run.
     */
    protected final boolean checkRunnable(boolean wrongSide, boolean wrongThread) {
        if (!wrongSide && !wrongThread) return true;
        if (!this.skipReported) this.reportSkip(wrongSide);
        return false;
    }

    /**
     * If this only works on the client, but the game is a dedicated server.
     */
    protected final boolean isOnWrongSide() {
        return this.isClientOnly() && !MainThread.isClient();
    }

    private void reportSkip(boolean wrongSide) {
        synchronized (this) {
            if (this.skipReported) return;
            this.skipReported = true;
        }
        LOGGER.warn("[PERSEPHONE] The {} '{}' only works {}, so it got skipped!", this.kind, this.getIdentifier(), wrongSide ? "on the client" : "in the thread of the game");
        this.onSkipped();
    }

    /**
     * Gets called once, the first time this gets skipped because of the thread or the side. Runs in the thread that tried to run it.
     */
    protected abstract void onSkipped();

    // ---------------------------------------- Texts ----------------------------------------

    /**
     * Gives all parameters without own localization key the one they have in the texts of the thing they belong to, which is {@code <localizationKey>.params.<name>}.
     */
    @NotNull
    protected static List<Parameter> localizeParameters(@NotNull String localizationKey, @NotNull List<Parameter> parameters) {
        return parameters.stream().map(parameter -> (parameter.getLocalizationKey() != null) ? parameter : parameter.toBuilder().localizationKey(localizationKey + ".params." + parameter.getName()).build()).toList();
    }

    @Override
    @NotNull
    public String toString() {
        return this.kind + " " + this.getIdentifier();
    }

}
