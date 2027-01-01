package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.event.EventType;
import de.keksuccino.persephone.level.raid.ActiveRaid;
import de.keksuccino.persephone.level.raid.RaidEvent;
import de.keksuccino.persephone.level.raid.RaidSnapshot;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterSyntax;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.registry.Category;
import org.jetbrains.annotations.NotNull;
import java.util.function.Function;

/**
 * Events about raids. The player is in the area of a raid while they see its raid bar, which is also the case for about 30 seconds after its end.
 *
 * <p>Only the server knows enough about raids, so these events only happen in singleplayer and on servers that have Persephone. {@link ActiveRaid} always has the current state, and also tells about every small change.</p>
 */
public final class RaidEvents {

    private static final Parameter RESULT = Parameter.builder("raid_result", ParameterType.CHOICE).options("victory", "defeat").build();
    private static final Parameter TOTAL_WAVES = SharedVariables.builder("raid_total_waves", ParameterType.INTEGER).example("5").build();
    private static final Parameter CURRENT_WAVE = SharedVariables.builder("raid_current_wave", ParameterType.INTEGER).example("3").build();
    private static final Parameter ALIVE_RAIDERS_COUNT = SharedVariables.builder("raid_alive_raiders_count", ParameterType.INTEGER).example("7").build();

    /** A raid started while the player was in its area. That's some seconds before the first wave, so there are no raiders yet. */
    public static final EventType<RaidSnapshot> STARTED = ClientEvents.<RaidSnapshot>builder("raid_started", Category.WORLD, Availability.WORLD)
            .variable(TOTAL_WAVES, raid -> ParameterSyntax.write(raid.totalWaves()))
            .source(raidSource(RaidEvent.Type.STARTED))
            .build();

    /** A raid ended in a victory or a defeat while the player was in its area. Raids that just disappear have no result, for example because the difficulty changed to peaceful, so this doesn't happen for them. */
    public static final EventType<RaidResult> FINISHED = withProgress(ClientEvents.<RaidResult>builder("raid_finished", Category.WORLD, Availability.WORLD)
            .variable(RESULT, result -> result.victory() ? "victory" : "defeat"), RaidResult::raid)
            .source(event -> ActiveRaid.EVENTS.register(raidEvent -> {
                if (raidEvent.type() == RaidEvent.Type.FINISHED) event.fire(new RaidResult(raidEvent.victory(), raidEvent.raid()));
            })::remove)
            .build();

    /** The player got into the area of a raid that already existed, also by joining the world or respawning there. If the raid starts around them, that's {@link #STARTED}. */
    public static final EventType<RaidSnapshot> AREA_ENTERED = withProgress(ClientEvents.<RaidSnapshot>builder("raid_area_entered", Category.WORLD, Availability.WORLD), raid -> raid)
            // The server answers with the raid that the player already is in
            .source(FirstAnswerFilter.createSource(() -> ActiveRaid.EVENTS, ActiveRaid::isKnown, event -> (event.type() == RaidEvent.Type.ENTERED) ? event.raid() : null))
            .legacyIdentifiers("enter_active_raid_area")
            .build();

    /** The player left the area of a raid that still exists, also by dying or changing the dimension. The data is the last state they saw. Doesn't happen when the raid itself disappears, and when the player leaves the world. */
    public static final EventType<RaidSnapshot> AREA_LEFT = withProgress(ClientEvents.<RaidSnapshot>builder("raid_area_left", Category.WORLD, Availability.WORLD), raid -> raid)
            .source(raidSource(RaidEvent.Type.LEFT))
            .legacyIdentifiers("leave_active_raid_area")
            .build();

    private RaidEvents() {
    }

    static void registerAll() {
        ClientEvents.register(STARTED, FINISHED, AREA_ENTERED, AREA_LEFT);
    }

    @NotNull
    private static <T> EventType.Builder<T> withProgress(@NotNull EventType.Builder<T> builder, @NotNull Function<T, RaidSnapshot> raid) {
        return builder
                .variable(CURRENT_WAVE, data -> ParameterSyntax.write(raid.apply(data).currentWave()))
                .variable(TOTAL_WAVES, data -> ParameterSyntax.write(raid.apply(data).totalWaves()))
                .variable(ALIVE_RAIDERS_COUNT, data -> ParameterSyntax.write(raid.apply(data).raiders().size()));
    }

    @NotNull
    private static EventType.Source<RaidSnapshot> raidSource(@NotNull RaidEvent.Type type) {
        return event -> ActiveRaid.EVENTS.register(raidEvent -> {
            if ((raidEvent.type() == type) && (raidEvent.raid() != null)) event.fire(raidEvent.raid());
        })::remove;
    }

    /**
     * @param victory If the player's side won.
     * @param raid The state of the raid when it ended.
     */
    public record RaidResult(boolean victory, @NotNull RaidSnapshot raid) {
    }

}
