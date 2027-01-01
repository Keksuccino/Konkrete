package de.keksuccino.persephone.condition.conditions.realtime;

import de.keksuccino.persephone.condition.ConditionContext;
import de.keksuccino.persephone.condition.conditions.BuiltInCondition;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterSyntax;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.parameter.ParameterValues;
import de.keksuccino.persephone.placeholder.placeholders.SharedParameters;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.registry.Category;
import de.keksuccino.persephone.system.TimeZones;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import java.time.DayOfWeek;
import java.time.InstantSource;
import java.time.LocalDateTime;
import java.time.Month;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.IntUnaryOperator;
import java.util.function.ToIntFunction;

/**
 * Is met while one part of the current date or time, like the month, is in the list of the user. Uses the time zone of the computer or another one, like {@code Europe/Berlin} or {@code UTC+2}.
 *
 * <p>Always uses the international calendar, so the same year works for everyone. The calendar of the system isn't the same everywhere. For example, its year is 543 years ahead on Thai systems.</p>
 */
@ApiStatus.Internal
public final class RealtimeCondition extends BuiltInCondition {

    /** The names of the options in the order of their enum, so checks don't have to create them. */
    private static final List<String> MONTHS = getOptionNames(Month.values());
    private static final List<String> WEEK_DAYS = getOptionNames(DayOfWeek.values());

    private static final Parameter YEAR = numbers("year").min(1).defaultValue("2027").example("2027, 2028").build();
    private static final Parameter MONTH = choices("month", MONTHS, index -> index + 1).defaultValue("december").build();
    private static final Parameter DAY = numbers("day").range(1, 31).defaultValue("1").example("1, 15").build();
    /** The numbers are the ones of {@link java.util.Calendar}, where Sunday is 1 and Monday is 2. */
    private static final Parameter WEEK_DAY = choices("week_day", WEEK_DAYS, index -> ((index + 1) % 7) + 1).defaultValue("monday").build();
    private static final Parameter HOUR = numbers("hour").range(0, 23).defaultValue("12").example("18, 19, 20").build();
    private static final Parameter MINUTE = numbers("minute").range(0, 59).defaultValue("0").example("0, 30").build();
    private static final Parameter SECOND = numbers("second").range(0, 59).defaultValue("0").example("0, 15, 30, 45").build();

    private final BiPredicate<ParameterValues, LocalDateTime> check;
    private final InstantSource clock;

    /**
     * @param check Gets the current date and time in the time zone of the user.
     * @param clock Where the current time comes from, which is {@link InstantSource#system()} in the game.
     */
    private RealtimeCondition(@NotNull String id, @NotNull Parameter parameter, @NotNull BiPredicate<ParameterValues, LocalDateTime> check, @NotNull InstantSource clock) {
        super(id, Category.REALTIME, Availability.EVERYWHERE, parameter, SharedParameters.TIME_ZONE);
        this.check = check;
        this.clock = clock;
        this.withLegacyIdentifiers("fancymenu_visibility_requirement_" + id);
    }

    // ---------------------------------------- Conditions ----------------------------------------

    @NotNull
    public static RealtimeCondition year(@NotNull InstantSource clock) {
        return ofNumber("is_realtime_year", YEAR, LocalDateTime::getYear, clock);
    }

    @NotNull
    public static RealtimeCondition month(@NotNull InstantSource clock) {
        return ofChoice("is_realtime_month", MONTH, time -> MONTHS.get(time.getMonth().ordinal()), clock);
    }

    /** The day of the month. */
    @NotNull
    public static RealtimeCondition day(@NotNull InstantSource clock) {
        return ofNumber("is_realtime_day", DAY, LocalDateTime::getDayOfMonth, clock);
    }

    @NotNull
    public static RealtimeCondition weekDay(@NotNull InstantSource clock) {
        return ofChoice("is_realtime_week_day", WEEK_DAY, time -> WEEK_DAYS.get(time.getDayOfWeek().ordinal()), clock);
    }

    /** From 0 to 23. */
    @NotNull
    public static RealtimeCondition hour(@NotNull InstantSource clock) {
        return ofNumber("is_realtime_hour", HOUR, LocalDateTime::getHour, clock);
    }

    @NotNull
    public static RealtimeCondition minute(@NotNull InstantSource clock) {
        return ofNumber("is_realtime_minute", MINUTE, LocalDateTime::getMinute, clock);
    }

    @NotNull
    public static RealtimeCondition second(@NotNull InstantSource clock) {
        return ofNumber("is_realtime_second", SECOND, LocalDateTime::getSecond, clock);
    }

    /**
     * @param numbers A list.
     */
    @NotNull
    private static RealtimeCondition ofNumber(@NotNull String id, @NotNull Parameter numbers, @NotNull ToIntFunction<LocalDateTime> currentNumber, @NotNull InstantSource clock) {
        return new RealtimeCondition(id, numbers, (values, time) -> values.containsNumber(numbers, currentNumber.applyAsInt(time)), clock);
    }

    /**
     * @param choices A list.
     */
    @NotNull
    private static RealtimeCondition ofChoice(@NotNull String id, @NotNull Parameter choices, @NotNull Function<LocalDateTime, String> currentChoice, @NotNull InstantSource clock) {
        return new RealtimeCondition(id, choices, (values, time) -> values.containsChoice(choices, currentChoice.apply(time)), clock);
    }

    // ---------------------------------------- Parameters ----------------------------------------

    @NotNull
    private static Parameter.Builder numbers(@NotNull String name) {
        return Parameter.builder(name, ParameterType.INTEGER).list();
    }

    /**
     * Every option can also be written as number, because placeholders return numbers.
     *
     * @param numberOfIndex Gets the index of an option and returns its number.
     */
    @NotNull
    private static Parameter.Builder choices(@NotNull String name, @NotNull List<String> options, @NotNull IntUnaryOperator numberOfIndex) {
        Parameter.Builder builder = Parameter.builder(name, ParameterType.CHOICE).list();
        for (int i = 0; i < options.size(); i++) {
            int number = numberOfIndex.applyAsInt(i);
            // The placeholder "calc" returns numbers like 5.0, and "realtime_month" ones like 05
            builder.option(options.get(i), Integer.toString(number), number + ".0", String.format(Locale.ROOT, "%02d", number));
        }
        return builder;
    }

    @NotNull
    private static List<String> getOptionNames(@NotNull Enum<?>[] values) {
        return Arrays.stream(values).map(ParameterSyntax::write).toList();
    }

    // ---------------------------------------- Checking ----------------------------------------

    @Override
    public boolean isMet(@NotNull ParameterValues values, @NotNull ConditionContext context) {
        // The time of the computer would be a wrong one for names that don't exist
        ZoneId timeZone = TimeZones.find(values.getString(SharedParameters.TIME_ZONE));
        return (timeZone != null) && this.check.test(values, LocalDateTime.ofInstant(this.clock.instant(), timeZone));
    }

}
