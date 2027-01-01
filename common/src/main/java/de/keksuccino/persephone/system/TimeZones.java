package de.keksuccino.persephone.system;

import de.keksuccino.persephone.parameter.ParameterLookups;
import de.keksuccino.persephone.util.BoundedConcurrentCache;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * Reads the time zones that people enter, for example in a parameter with the suggestions of {@link ParameterLookups#TIME_ZONES}.
 *
 * <pre>{@code
 * LocalTime time = LocalTime.now(TimeZones.get("Europe/Berlin"));
 * }</pre>
 *
 * <p>Everything in here is fast enough for every frame, and works in every thread. Names can be like {@code Europe/Berlin}, {@code UTC+2} or {@code +05:30}. Upper and lower case and whitespace around them don't matter.
 * {@link ParameterLookups#SYSTEM_TIME_ZONE} and empty names mean the time zone of the computer.</p>
 */
public final class TimeZones {

    /** Empty for names that aren't valid, because finding that out is slow. */
    private static final BoundedConcurrentCache<String, Optional<ZoneId>> ZONES = new BoundedConcurrentCache<>(256, 65_536L, (name, zone) -> 64L + name.length());

    private TimeZones() {
    }

    /**
     * Finds a time zone by its name.
     *
     * @return Also the time zone of the computer for names that don't exist, so there always is a result. Use {@link #find(String)} if the wrong time is worse than none.
     */
    @NotNull
    public static ZoneId get(@NotNull String name) {
        return Objects.requireNonNullElseGet(find(name), ZoneId::systemDefault);
    }

    /**
     * If there is a time zone with this name.
     */
    public static boolean exists(@NotNull String name) {
        return find(name) != null;
    }

    /**
     * Finds a time zone by its name.
     *
     * @return NULL if it doesn't exist.
     */
    @Nullable
    public static ZoneId find(@NotNull String name) {
        if (name.isBlank() || ParameterLookups.SYSTEM_TIME_ZONE.equalsIgnoreCase(name.strip())) return ZoneId.systemDefault();
        Optional<ZoneId> zone = ZONES.get(name);
        if (zone == null) {
            zone = parse(name.strip());
            ZONES.put(name, zone);
        }
        return zone.orElse(null);
    }

    @NotNull
    private static Optional<ZoneId> parse(@NotNull String name) {
        Optional<ZoneId> zone = tryParse(name);
        if (zone.isPresent()) return zone;
        // Java only knows the exact names
        for (String id : ZoneId.getAvailableZoneIds()) {
            if (id.equalsIgnoreCase(name)) return tryParse(id);
        }
        // All others that exist only have upper case letters, like "UTC+2"
        return tryParse(name.toUpperCase(Locale.ROOT));
    }

    @NotNull
    private static Optional<ZoneId> tryParse(@NotNull String name) {
        try {
            return Optional.of(ZoneId.of(name));
        } catch (DateTimeException ex) {
            return Optional.empty();
        }
    }

}
