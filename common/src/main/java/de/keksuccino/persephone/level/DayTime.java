package de.keksuccino.persephone.level;

import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;

/**
 * The time of day in a world as normal clock time. A day starts at 6:00 and has 24000 ticks, so an hour has 1000.
 *
 * @param ticks The ticks since the first morning of the world, like {@link Level#getDefaultClockTime()} returns it.
 */
public record DayTime(long ticks) {

    public static final int TICKS_PER_DAY = 24000;

    private static final int TICKS_PER_HOUR = 1000;
    private static final int FIRST_HOUR = 6;

    /**
     * Returns the current time in a dimension, on the client or the server. The returned object doesn't change, so ask for a new one every time.
     *
     * <p>In dimensions without a clock of their own, like the Nether, it's always 6:00 on day 0, which are 0 ticks.</p>
     */
    @NotNull
    public static DayTime of(@NotNull Level level) {
        return new DayTime(level.getDefaultClockTime());
    }

    /**
     * @return How many days are over. A day ends in the morning at 6:00, not at midnight.
     */
    public long day() {
        return Math.floorDiv(this.ticks, (long) TICKS_PER_DAY);
    }

    /**
     * @return 0 to 23.
     */
    public int hour() {
        return ((Math.floorMod(this.ticks, TICKS_PER_DAY) / TICKS_PER_HOUR) + FIRST_HOUR) % 24;
    }

    /**
     * @return 1 to 12.
     */
    public int hourOfHalfDay() {
        int hour = this.hour() % 12;
        return (hour == 0) ? 12 : hour;
    }

    /**
     * @return 0 to 59.
     */
    public int minute() {
        return ((Math.floorMod(this.ticks, TICKS_PER_HOUR)) * 60) / TICKS_PER_HOUR;
    }

}
