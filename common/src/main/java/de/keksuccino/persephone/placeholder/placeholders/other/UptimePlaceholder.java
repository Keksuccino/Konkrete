package de.keksuccino.persephone.placeholder.placeholders.other;

import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderCategory;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import org.jetbrains.annotations.NotNull;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * How long the game already runs. Starts counting when the placeholder gets registered, which is while the game loads its mods.
 */
public final class UptimePlaceholder extends BuiltInPlaceholder {

    private static final String AS_MILLISECONDS = "output_as_millis";

    private final LongSupplier clockNanos;
    private volatile long startNanos;

    public UptimePlaceholder() {
        this(System::nanoTime);
    }

    UptimePlaceholder(@NotNull LongSupplier clockNanos) {
        super("uptime_duration", PlaceholderCategory.OTHER, AS_MILLISECONDS, "false");
        this.clockNanos = clockNanos;
        this.startNanos = clockNanos.getAsLong();
    }

    @Override
    public void onRegistered() {
        this.startNanos = this.clockNanos.getAsLong();
    }

    @Override
    @NotNull
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        TimeUnit unit = dps.getBoolean(AS_MILLISECONDS, false) ? TimeUnit.MILLISECONDS : TimeUnit.SECONDS;
        return Long.toString(unit.convert(this.clockNanos.getAsLong() - this.startNanos, TimeUnit.NANOSECONDS));
    }

}
