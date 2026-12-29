package de.keksuccino.persephone.placeholder.placeholders.realtime;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterLookups;
import de.keksuccino.persephone.placeholder.BoundedConcurrentCache;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderAvailability;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.SharedParameters;
import de.keksuccino.persephone.registry.Category;
import org.jetbrains.annotations.NotNull;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.Calendar;
import java.util.Optional;
import java.util.TimeZone;
import java.util.function.Function;

/**
 * A part of the current date or time, in the time zone of the computer or another one, like {@code Europe/Berlin} or {@code UTC+2}.
 */
public class RealtimePlaceholder extends BuiltInPlaceholder {

    /** Empty for names that aren't valid. */
    private static final BoundedConcurrentCache<String, Optional<TimeZone>> TIME_ZONES = new BoundedConcurrentCache<>(256, 65_536L, (name, timeZone) -> 64L + name.length());

    private final Function<Calendar, String> value;

    public RealtimePlaceholder(@NotNull String id, @NotNull Function<Calendar, String> value) {
        this(id, value, SharedParameters.TIME_ZONE);
    }

    protected RealtimePlaceholder(@NotNull String id, @NotNull Function<Calendar, String> value, @NotNull Parameter... parameters) {
        super(id, Category.REALTIME, PlaceholderAvailability.EVERYWHERE, parameters);
        this.value = value;
    }

    /**
     * Has a leading zero for numbers below 10.
     */
    @NotNull
    public static String toTwoDigits(int number) {
        return (number < 10) ? ("0" + number) : Integer.toString(number);
    }

    @Override
    @NotNull
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        return this.value.apply(getCalendar(dps));
    }

    /**
     * Uses the calendar of the system, so the year isn't the same everywhere. For example, it is 543 years ahead on Thai systems.
     */
    @NotNull
    protected static Calendar getCalendar(@NotNull DeserializedPlaceholderString dps) {
        return Calendar.getInstance(getTimeZone(dps.getString(SharedParameters.TIME_ZONE)));
    }

    @NotNull
    static TimeZone getTimeZone(@NotNull String name) {
        if (name.isBlank() || ParameterLookups.SYSTEM_TIME_ZONE.equalsIgnoreCase(name)) return TimeZone.getDefault();
        Optional<TimeZone> timeZone = TIME_ZONES.get(name);
        if (timeZone == null) {
            timeZone = parseTimeZone(name);
            TIME_ZONES.put(name, timeZone);
        }
        return timeZone.isPresent() ? timeZone.get() : TimeZone.getDefault();
    }

    @NotNull
    private static Optional<TimeZone> parseTimeZone(@NotNull String name) {
        try {
            return Optional.of(TimeZone.getTimeZone(ZoneId.of(name.trim())));
        } catch (DateTimeException ex) {
            return Optional.empty();
        }
    }

}
