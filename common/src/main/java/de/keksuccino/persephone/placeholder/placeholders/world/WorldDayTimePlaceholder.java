package de.keksuccino.persephone.placeholder.placeholders.world;

import de.keksuccino.persephone.level.DayTime;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.placeholders.SharedParameters;
import de.keksuccino.persephone.placeholder.placeholders.realtime.RealtimePlaceholder;
import de.keksuccino.persephone.registry.Category;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The hour or minute that a clock in the world would show, always with two digits. Days start at 6 o'clock, which is also what both show outside of worlds.
 */
public final class WorldDayTimePlaceholder extends WorldPlaceholder {

    private final boolean hour;

    private WorldDayTimePlaceholder(@NotNull String id, boolean hour, @NotNull Parameter... parameters) {
        super(id, Category.WORLD, hour ? formatHour(0L, false) : formatMinute(0L), parameters);
        this.hour = hour;
    }

    @NotNull
    public static WorldDayTimePlaceholder hour() {
        return new WorldDayTimePlaceholder("world_daytime_hour", true, SharedParameters.TWELVE_HOUR_FORMAT);
    }

    @NotNull
    public static WorldDayTimePlaceholder minute() {
        return new WorldDayTimePlaceholder("world_daytime_minute", false);
    }

    @Override
    @Nullable
    protected String read(@NotNull DeserializedPlaceholderString dps, @NotNull LocalPlayer player, @NotNull ClientLevel level) {
        long time = level.getDefaultClockTime();
        return this.hour ? formatHour(time, dps.getBoolean(SharedParameters.TWELVE_HOUR_FORMAT)) : formatMinute(time);
    }

    @NotNull
    static String formatHour(long time, boolean twelveHourFormat) {
        DayTime dayTime = new DayTime(time);
        return RealtimePlaceholder.toTwoDigits(twelveHourFormat ? dayTime.hourOfHalfDay() : dayTime.hour());
    }

    @NotNull
    static String formatMinute(long time) {
        return RealtimePlaceholder.toTwoDigits(new DayTime(time).minute());
    }

}
