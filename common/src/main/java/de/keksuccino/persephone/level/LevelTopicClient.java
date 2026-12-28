package de.keksuccino.persephone.level;

import de.keksuccino.persephone.lifecycle.ClientHook;
import de.keksuccino.persephone.lifecycle.ClientHooks;
import de.keksuccino.persephone.networking.PersephonePackets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicIntegerArray;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Tells the server which {@link LevelTopic}s the client needs right now, so the server only does the work and sends the data for them.
 *
 * <p>A topic is needed while it has listeners, and for some seconds after something asked for its data. The server forgets everything when the player leaves, so the client asks again after every join.</p>
 */
@ApiStatus.Internal
public final class LevelTopicClient {

    /** Only {@link #use} and {@link #addUser} work in every thread, everything else needs the main thread. */
    public static final LevelTopicClient INSTANCE = new LevelTopicClient(LevelTopicClient::getSession, topics -> PersephonePackets.CHANNEL.isServerReady() && PersephonePackets.CHANNEL.sendToServer(new LevelTopicsPacket(topics)).isSent());

    private static final int UNUSED_AFTER_TICKS = 200;

    private final Supplier<Object> session;
    private final Predicate<Set<LevelTopic>> sender;
    private final Map<LevelTopic, User> users = new EnumMap<>(LevelTopic.class);
    /** The tick in which something asked for the data of a topic the last time. */
    private final AtomicIntegerArray lastUses = new AtomicIntegerArray(LevelTopic.values().length);
    private volatile int currentTick = UNUSED_AFTER_TICKS;
    @Nullable
    private volatile ClientHook.Listener tickListener;

    // Only get used in the main thread
    @Nullable
    private Object sentSession;
    private Set<LevelTopic> sentTopics = EnumSet.noneOf(LevelTopic.class);

    /**
     * @param session Returns an object that is a different one after every join, or NULL if the player is in no world.
     * @param sender Tells the server which topics are needed from now on. Returns FALSE if the server can't get asked, or not yet.
     */
    LevelTopicClient(@NotNull Supplier<Object> session, @NotNull Predicate<Set<LevelTopic>> sender) {
        this.session = session;
        this.sender = sender;
    }

    /**
     * @return Changes with every join, also if a proxy sends the player to another server without closing the connection. NULL if the player is in no world.
     */
    @Nullable
    public static Object getSession() {
        // Not Minecraft#getConnection, because that one fails if the player leaves while another thread calls it
        LocalPlayer player = Minecraft.getInstance().player;
        return (player != null) ? player.connection : null;
    }

    public synchronized void addUser(@NotNull LevelTopic topic, @NotNull User user) {
        this.users.put(topic, user);
    }

    /**
     * Has to get called every time something asks for the data of the topic, or listens to it. Fast enough for every frame.
     */
    public void use(@NotNull LevelTopic topic) {
        this.lastUses.set(topic.ordinal(), this.currentTick);
        if (this.tickListener == null) this.startTicking();
    }

    private synchronized void startTicking() {
        if (this.tickListener == null) this.tickListener = ClientHooks.TICK_START.register(this::tick);
    }

    void tick() {
        this.currentTick++;
        Object currentSession = this.session.get();
        if (currentSession != this.sentSession) {
            this.sentSession = currentSession;
            this.sentTopics = EnumSet.noneOf(LevelTopic.class);
        }
        Set<LevelTopic> neededTopics = this.getNeededTopics();
        if (neededTopics.equals(this.sentTopics)) {
            if (neededTopics.isEmpty()) this.stopTicking();
            return;
        }
        if ((currentSession == null) || !this.sender.test(neededTopics)) return;
        for (LevelTopic topic : this.sentTopics) {
            // From now on, nothing keeps the data up to date anymore
            if (!neededTopics.contains(topic)) this.users.get(topic).clear();
        }
        this.sentTopics = neededTopics;
    }

    @NotNull
    private synchronized Set<LevelTopic> getNeededTopics() {
        Set<LevelTopic> topics = EnumSet.noneOf(LevelTopic.class);
        this.users.forEach((topic, user) -> {
            if (((this.currentTick - this.lastUses.get(topic.ordinal())) < UNUSED_AFTER_TICKS) || user.hasListeners()) topics.add(topic);
        });
        return topics;
    }

    private synchronized void stopTicking() {
        ClientHook.Listener listener = this.tickListener;
        if (listener == null) return;
        listener.remove();
        this.tickListener = null;
        this.sentSession = null;
        // Another thread could have used a topic right before that, and it only starts the ticking if it sees that there is none
        if (!this.getNeededTopics().isEmpty()) this.startTicking();
    }

    /**
     * The code that keeps the data of a topic.
     */
    public interface User {

        boolean hasListeners();

        /**
         * Forgets all data, because the server stops to send changes.
         */
        void clear();

    }

}
