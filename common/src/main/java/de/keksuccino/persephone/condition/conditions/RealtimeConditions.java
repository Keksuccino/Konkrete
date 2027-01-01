package de.keksuccino.persephone.condition.conditions;

import de.keksuccino.persephone.condition.conditions.realtime.RealtimeCondition;
import java.time.InstantSource;

/**
 * Conditions about the date and time of the real world.
 */
final class RealtimeConditions {

    private RealtimeConditions() {
    }

    static void registerAll() {
        InstantSource clock = InstantSource.system();
        BuiltInCondition.register(RealtimeCondition.year(clock));
        BuiltInCondition.register(RealtimeCondition.month(clock));
        BuiltInCondition.register(RealtimeCondition.day(clock));
        BuiltInCondition.register(RealtimeCondition.weekDay(clock));
        BuiltInCondition.register(RealtimeCondition.hour(clock));
        BuiltInCondition.register(RealtimeCondition.minute(clock));
        BuiltInCondition.register(RealtimeCondition.second(clock));
    }

}
