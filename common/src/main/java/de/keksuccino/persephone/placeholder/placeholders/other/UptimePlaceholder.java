package de.keksuccino.persephone.placeholder.placeholders.other;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderAvailability;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import de.keksuccino.persephone.registry.Category;
import org.jetbrains.annotations.NotNull;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * How long the game already runs. Starts counting when the placeholder gets registered, which is while the game loads its mods.
 */
public final class UptimePlaceholder extends BuiltInPlaceholder {

    private static final Parameter AS_MILLISECONDS = Parameter.builder("output_as_millis", ParameterType.BOOLEAN).defaultValue("false").optional().build();

    private final LongSupplier clockNanos;
    private volatile long startNanos;

    public UptimePlaceholder() {
        this(System::nanoTime);
    }

    UptimePlaceholder(@NotNull LongSupplier clockNanos) {
        super("uptime_duration", Category.SYSTEM, PlaceholderAvailability.EVERYWHERE, AS_MILLISECONDS);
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
        TimeUnit unit = dps.getBoolean(AS_MILLISECONDS) ? TimeUnit.MILLISECONDS : TimeUnit.SECONDS;
        return Long.toString(unit.convert(this.clockNanos.getAsLong() - this.startNanos, TimeUnit.NANOSECONDS));
    }

}
