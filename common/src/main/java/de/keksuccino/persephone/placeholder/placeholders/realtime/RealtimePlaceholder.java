package de.keksuccino.persephone.placeholder.placeholders.realtime;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.SharedParameters;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.registry.Category;
import de.keksuccino.persephone.system.TimeZones;
import org.jetbrains.annotations.NotNull;
import java.util.Calendar;
import java.util.TimeZone;
import java.util.function.Function;

/**
 * A part of the current date or time, in the time zone of the computer or another one, like {@code Europe/Berlin} or {@code UTC+2}.
 */
public class RealtimePlaceholder extends BuiltInPlaceholder {

    private final Function<Calendar, String> value;

    public RealtimePlaceholder(@NotNull String id, @NotNull Function<Calendar, String> value) {
        this(id, value, SharedParameters.TIME_ZONE);
    }

    protected RealtimePlaceholder(@NotNull String id, @NotNull Function<Calendar, String> value, @NotNull Parameter... parameters) {
        super(id, Category.REALTIME, Availability.EVERYWHERE, parameters);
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
        return Calendar.getInstance(TimeZone.getTimeZone(TimeZones.get(dps.getString(SharedParameters.TIME_ZONE))));
    }

}
