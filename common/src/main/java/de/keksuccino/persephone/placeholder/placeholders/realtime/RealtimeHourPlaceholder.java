package de.keksuccino.persephone.placeholder.placeholders.realtime;

import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import org.jetbrains.annotations.NotNull;
import java.util.Calendar;

/**
 * The current hour, either from 00 to 23 or from 01 to 12.
 */
public final class RealtimeHourPlaceholder extends RealtimePlaceholder {

    private static final String TWELVE_HOUR_FORMAT = "twelve_hour_format";

    public RealtimeHourPlaceholder() {
        super("realtimehour", calendar -> toTwoDigits(calendar.get(Calendar.HOUR_OF_DAY)), TWELVE_HOUR_FORMAT, "false", TIME_ZONE, SYSTEM_TIME_ZONE);
    }

    @Override
    @NotNull
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        if (!dps.getBoolean(TWELVE_HOUR_FORMAT, false)) return super.getReplacementFor(dps);
        int hour = getCalendar(dps).get(Calendar.HOUR);
        return toTwoDigits((hour == 0) ? 12 : hour);
    }

}
