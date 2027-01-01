package de.keksuccino.persephone.event.client;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Knows for how long the player survived since their last death. Only the server really knows that, and it only tells when the client asks for the statistics. So this asks once after joining, and counts on its own from there.
 */
final class SurvivalTime {

    private final Runnable statisticsRequester;
    @Nullable
    private Object session;
    /** The last value that the server sent. Statistics stay the same until the client asks again, also after dying. */
    private int lastStatistic;
    private long ticks;

    /**
     * @param statisticsRequester Asks the server for the statistics. Gets called once per session.
     */
    SurvivalTime(@NotNull Runnable statisticsRequester) {
        this.statisticsRequester = statisticsRequester;
    }

    /**
     * Has to get called after every tick in which the game isn't paused.
     *
     * @param currentSession A different object after every join, and NULL if the player is in no world.
     * @param statistic The ticks since the last death, like they are in the statistics of the client right now. 0 if the server never sent them.
     */
    void tick(@Nullable Object currentSession, int statistic, boolean alive) {
        boolean joined = currentSession != this.session;
        this.session = currentSession;
        if (currentSession == null) return;
        if (joined) this.statisticsRequester.run();
        if (joined || (statistic != this.lastStatistic)) {
            this.lastStatistic = statistic;
            this.ticks = statistic;
        } else if (alive) {
            this.ticks++;
        }
    }

    /**
     * Has to get called when the player dies.
     *
     * @return How many ticks they survived.
     */
    long finish() {
        long survived = this.ticks;
        this.ticks = 0L;
        return survived;
    }

}
