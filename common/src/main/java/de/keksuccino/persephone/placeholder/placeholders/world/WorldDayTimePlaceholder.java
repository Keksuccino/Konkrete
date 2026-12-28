package de.keksuccino.persephone.placeholder.placeholders.world;

import de.keksuccino.persephone.level.DayTime;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderCategory;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The hour or minute that a clock in the world would show, always with two digits. Days start at 6 o'clock, which is also what both show outside of worlds.
 */
public final class WorldDayTimePlaceholder extends WorldPlaceholder {

    private static final String TWELVE_HOUR_FORMAT = "twelve_hour_format";
    private static final int TICKS_PER_HOUR = 1000;
    private static final float TICKS_PER_MINUTE = 16.6F;

    private final boolean hour;

    private WorldDayTimePlaceholder(@NotNull String id, boolean hour, @NotNull String... namesAndExamples) {
        super(id, PlaceholderCategory.WORLD, hour ? formatHour(0L, false) : formatMinute(0L), namesAndExamples);
        this.hour = hour;
    }

    @NotNull
    public static WorldDayTimePlaceholder hour() {
        return new WorldDayTimePlaceholder("world_daytime_hour", true, TWELVE_HOUR_FORMAT, "false");
    }

    @NotNull
    public static WorldDayTimePlaceholder minute() {
        return new WorldDayTimePlaceholder("world_daytime_minute", false);
    }

    @Override
    @Nullable
    protected String read(@NotNull DeserializedPlaceholderString dps, @NotNull LocalPlayer player, @NotNull ClientLevel level) {
        long time = level.getDefaultClockTime();
        return this.hour ? formatHour(time, dps.getBoolean(TWELVE_HOUR_FORMAT, false)) : formatMinute(time);
    }

    @NotNull
    static String formatHour(long time, boolean twelveHourFormat) {
        DayTime dayTime = new DayTime(time);
        return withTwoDigits(twelveHourFormat ? dayTime.hourOfHalfDay() : dayTime.hour());
    }

    /**
     * Doesn't use {@link DayTime#minute()}, because that one rounds differently, and texts of users can compare this with certain minutes. 60 of these minutes are a bit shorter than an hour, so the last one also has the 4 ticks that are left.
     */
    @NotNull
    static String formatMinute(long time) {
        long minute = (long) ((time % TICKS_PER_HOUR) / TICKS_PER_MINUTE);
        return withTwoDigits(Math.min(minute, 59L));
    }

    @NotNull
    private static String withTwoDigits(long number) {
        return (number < 10L) ? ("0" + number) : String.valueOf(number);
    }

}
