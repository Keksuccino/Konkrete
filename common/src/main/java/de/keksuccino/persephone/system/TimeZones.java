package de.keksuccino.persephone.system;

import de.keksuccino.persephone.parameter.ParameterLookups;
import de.keksuccino.persephone.util.BoundedConcurrentCache;
import org.jetbrains.annotations.NotNull;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.Optional;

/**
 * Reads the time zones that people enter, for example in a parameter with the suggestions of {@link ParameterLookups#TIME_ZONES}.
 *
 * <pre>{@code
 * LocalTime time = LocalTime.now(TimeZones.get("Europe/Berlin"));
 * }</pre>
 */
public final class TimeZones {

    /** Empty for names that aren't valid, because finding that out is slow. */
    private static final BoundedConcurrentCache<String, Optional<ZoneId>> ZONES = new BoundedConcurrentCache<>(256, 65_536L, (name, zone) -> 64L + name.length());

    private TimeZones() {
    }

    /**
     * Finds a time zone by its name. Fast enough for every frame, and works in every thread.
     *
     * @param name Like {@code Europe/Berlin}, {@code UTC+2} or {@code +05:30}. Upper and lower case matter, but whitespace around it doesn't.
     * @return The time zone of the computer for {@link ParameterLookups#SYSTEM_TIME_ZONE}, empty names, and all names that don't exist.
     */
    @NotNull
    public static ZoneId get(@NotNull String name) {
        if (name.isBlank() || ParameterLookups.SYSTEM_TIME_ZONE.equalsIgnoreCase(name.strip())) return ZoneId.systemDefault();
        Optional<ZoneId> zone = ZONES.get(name);
        if (zone == null) {
            zone = parse(name.strip());
            ZONES.put(name, zone);
        }
        return zone.isPresent() ? zone.get() : ZoneId.systemDefault();
    }

    @NotNull
    private static Optional<ZoneId> parse(@NotNull String name) {
        try {
            return Optional.of(ZoneId.of(name));
        } catch (DateTimeException ex) {
            return Optional.empty();
        }
    }

}
