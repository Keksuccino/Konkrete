package de.keksuccino.persephone.level.raid;

import de.keksuccino.persephone.level.LevelHook;
import de.keksuccino.persephone.level.LevelTopic;
import de.keksuccino.persephone.level.LevelTopicClient;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The raid whose raid bar the player sees right now, on the client. Only the server knows more about it than the bar shows, so this only works in singleplayer and on servers that have Persephone.
 *
 * <pre>{@code
 * RaidSnapshot raid = ActiveRaid.get();
 * if (raid != null) drawText("Wave " + raid.currentWave() + " of " + raid.totalWaves());
 *
 * ActiveRaid.EVENTS.register(event -> {
 *     if (event.type() == RaidEvent.Type.FINISHED) playMusic(event.victory());
 * });
 * }</pre>
 *
 * <p>The server only sends this to players whose game asks for it, which starts with the first call or listener. So there is no raid until the answer is there, see {@link #isKnown()}. A raid that
 * the player already is in comes as {@link RaidEvent.Type#ENTERED}. It stops 10 seconds after the last call, but never while there is a listener.</p>
 */
public final class ActiveRaid {

    /**
     * Everything that happens to the raids the player is in. {@link #get()} already returns the new state then. Remove the listeners when nobody needs them anymore, because the server has to send all
     * changes for as long as there are any.
     */
    public static final LevelHook<RaidEvent> EVENTS = new LevelHook<>("raid event", ActiveRaid::use);

    private static final ClientRaids RAIDS = new ClientRaids(LevelTopicClient::getSession);

    static {
        LevelTopicClient.INSTANCE.addUser(LevelTopic.RAIDS, new LevelTopicClient.User() {

            @Override
            public boolean hasListeners() {
                return EVENTS.hasListeners();
            }

            @Override
            public void clear() {
                RAIDS.clear();
            }

        });
    }

    private ActiveRaid() {
    }

    /**
     * Returns the raid whose raid bar the player sees right now. Works in every thread, and is fast enough for every frame. The raid still exists for about 30 seconds after it ended.
     *
     * <p>The first call only asks the server, and returns NULL until the answer is there. So this only works for code that calls it again and again, or while {@link #EVENTS} has a listener. After 10
     * seconds without a call or a listener, it starts from the beginning.</p>
     *
     * @return NULL if the player is not in the area of a raid, and as long as the server didn't tell, see {@link #isKnown()}.
     */
    @Nullable
    public static RaidSnapshot get() {
        use();
        return RAIDS.getActive();
    }

    /**
     * Tells if the server already answered. Only then, {@link #get()} returning NULL really means that the player is in no raid. Works in every thread.
     *
     * <p>Also asks the server like {@link #get()} does, so the first call always returns FALSE if nothing asked before.</p>
     *
     * @return Always FALSE on servers without Persephone, and while the player is in no world.
     */
    public static boolean isKnown() {
        use();
        return RAIDS.areKnown();
    }

    private static void use() {
        LevelTopicClient.INSTANCE.use(LevelTopic.RAIDS);
    }

    /**
     * Gets called when the server sent something, never call this yourself.
     */
    @ApiStatus.Internal
    public static void update(@NotNull RaidPacket packet) {
        RaidEvent event = packet.toEvent();
        if (event == null) return;
        RAIDS.apply(event);
        EVENTS.run(event);
    }

    /**
     * Gets called when the server told about all raids that the player is in, never call this yourself.
     */
    @ApiStatus.Internal
    public static void markAsKnown() {
        RAIDS.markAsKnown();
    }

}
