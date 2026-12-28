package de.keksuccino.persephone.rendering.glsl;

import org.jetbrains.annotations.NotNull;
import java.nio.ByteBuffer;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.IsoFields;
import java.util.function.Supplier;

/**
 * The date and time in the time zone of the user. Only calculates them again when a new second starts.
 */
final class GlslDate {

    private static final long MILLIS_PER_SECOND = 1000L;

    private long unixSeconds = Long.MIN_VALUE;
    private int milliseconds;
    private ZonedDateTime date;
    private int secondOfDay;
    private int weekOfYear;

    void update(long unixMillis, @NotNull Supplier<ZoneId> zone) {
        this.milliseconds = (int)Math.floorMod(unixMillis, MILLIS_PER_SECOND);
        long seconds = Math.floorDiv(unixMillis, MILLIS_PER_SECOND);
        if (seconds == this.unixSeconds) return;
        this.unixSeconds = seconds;
        this.date = Instant.ofEpochSecond(seconds).atZone(zone.get());
        this.secondOfDay = this.date.toLocalTime().toSecondOfDay();
        this.weekOfYear = this.date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
    }

    void write(@NotNull ByteBuffer target) {
        GlslBuiltIn.DATE.put(target, this.date.getYear(), this.date.getMonthValue(), this.date.getDayOfMonth(), this.secondOfDay + (this.milliseconds / (float)MILLIS_PER_SECOND));
        GlslBuiltIn.DATE_PARTS.putInt(target, this.date.getYear(), this.date.getMonthValue(), this.date.getDayOfMonth(), this.date.getDayOfWeek().getValue());
        GlslBuiltIn.TIME_PARTS.putInt(target, this.date.getHour(), this.date.getMinute(), this.date.getSecond(), this.milliseconds);
        GlslBuiltIn.DAY_OF_YEAR.putInt(target, this.date.getDayOfYear());
        GlslBuiltIn.WEEK_OF_YEAR.putInt(target, this.weekOfYear);
        GlslBuiltIn.UNIX_TIME_SECONDS.putInt(target, (int)this.unixSeconds);
        GlslBuiltIn.UNIX_TIME_MILLISECONDS.putInt(target, this.milliseconds);
    }

}
