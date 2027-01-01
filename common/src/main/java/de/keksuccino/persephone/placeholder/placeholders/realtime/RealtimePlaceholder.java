package de.keksuccino.persephone.placeholder.placeholders.realtime;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.SharedParameters;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.registry.Category;
import de.keksuccino.persephone.system.TimeZones;
import org.jetbrains.annotations.NotNull;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.function.Function;

/**
 * A part of the current date or time, in the time zone of the computer or another one, like {@code Europe/Berlin} or {@code UTC+2}.
 *
 * <p>Always uses the international calendar, so the same year shows up for everyone. The calendar of the system isn't the same everywhere. For example, its year is 543 years ahead on Thai systems.</p>
 */
public class RealtimePlaceholder extends BuiltInPlaceholder {

    private final Function<ZonedDateTime, String> value;

    /**
     * @param value Gets the current date and time in the time zone of the user.
     */
    public RealtimePlaceholder(@NotNull String id, @NotNull Function<ZonedDateTime, String> value) {
        this(id, value, SharedParameters.TIME_ZONE);
    }

    protected RealtimePlaceholder(@NotNull String id, @NotNull Function<ZonedDateTime, String> value, @NotNull Parameter... parameters) {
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
        return this.value.apply(this.getTime(dps));
    }

    /**
     * Uses the time zone of the computer if the one of the user doesn't exist, because a clock with the wrong time still is better than a broken one. That gets logged.
     */
    @NotNull
    protected final ZonedDateTime getTime(@NotNull DeserializedPlaceholderString dps) {
        ZoneId timeZone = TimeZones.find(dps.getString(SharedParameters.TIME_ZONE));
        if (timeZone != null) return ZonedDateTime.now(timeZone);
        this.logProblem(dps, "There is no time zone with this name, so it uses the one of the computer", null);
        return ZonedDateTime.now();
    }

}
