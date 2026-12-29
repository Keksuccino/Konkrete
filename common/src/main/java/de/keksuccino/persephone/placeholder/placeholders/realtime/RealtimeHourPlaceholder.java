package de.keksuccino.persephone.placeholder.placeholders.realtime;

import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.placeholders.SharedParameters;
import org.jetbrains.annotations.NotNull;
import java.util.Calendar;

/**
 * The current hour, either from 00 to 23 or from 01 to 12.
 */
public final class RealtimeHourPlaceholder extends RealtimePlaceholder {

    public RealtimeHourPlaceholder() {
        super("realtime_hour", calendar -> toTwoDigits(calendar.get(Calendar.HOUR_OF_DAY)), SharedParameters.TWELVE_HOUR_FORMAT, SharedParameters.TIME_ZONE);
        this.withLegacyIdentifiers("realtimehour");
    }

    @Override
    @NotNull
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        if (!dps.getBoolean(SharedParameters.TWELVE_HOUR_FORMAT)) return super.getReplacementFor(dps);
        int hour = getCalendar(dps).get(Calendar.HOUR);
        return toTwoDigits((hour == 0) ? 12 : hour);
    }

}
