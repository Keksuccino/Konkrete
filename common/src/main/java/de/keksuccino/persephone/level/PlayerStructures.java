package de.keksuccino.persephone.level;

import de.keksuccino.persephone.networking.RequestType;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * The structures the player is in, on the client. Only the server knows them, so this only works in singleplayer and on servers that have Persephone.
 *
 * <pre>{@code
 * PlayerStructures structures = PlayerStructures.of(StructurePrecision.PIECE);
 * structures.entered().register(id -> LOGGER.info("Welcome to {}", id));
 * boolean inMansion = structures.contains(Identifier.withDefaultNamespace("mansion"));
 * }</pre>
 *
 * <p>The server only checks this for players whose game asks for it, which starts with the first call or listener. So there are no structures until the answer is there, see {@link #isKnown()}.
 * It stops 10 seconds after the last call, and the next one starts from the beginning. So either call the methods again and again, like in every tick, or register a listener.</p>
 *
 * <p>Listeners keep the server busy for as long as they are registered, so only register them while something needs them, and remove them after that. A mod that always has one would make the server
 * search for structures around every player with the mod, all the time.</p>
 *
 * <p>After leaving a structure, it still counts for one or two seconds, so walking along its border doesn't make it switch all the time.</p>
 */
public final class PlayerStructures {

    private static final Map<StructurePrecision, PlayerStructures> INSTANCES = createInstances();

    private final LevelTopic topic;
    private final SessionValue<Set<Identifier>> structures = new SessionValue<>(LevelTopicClient::getSession);
    private final LevelHook<Identifier> entered;
    private final LevelHook<Identifier> left;

    private PlayerStructures(@NotNull StructurePrecision precision) {
        this.topic = LevelTopic.of(precision);
        this.entered = new LevelHook<>("structure entered", this::use);
        this.left = new LevelHook<>("structure left", this::use);
        LevelTopicClient.INSTANCE.addUser(this.topic, new LevelTopicClient.User() {

            @Override
            public boolean hasListeners() {
                return PlayerStructures.this.entered.hasListeners() || PlayerStructures.this.left.hasListeners();
            }

            @Override
            public void clear() {
                PlayerStructures.this.structures.set(null);
            }

        });
    }

    @NotNull
    private static Map<StructurePrecision, PlayerStructures> createInstances() {
        Map<StructurePrecision, PlayerStructures> instances = new EnumMap<>(StructurePrecision.class);
        for (StructurePrecision precision : StructurePrecision.values()) {
            instances.put(precision, new PlayerStructures(precision));
        }
        return instances;
    }

    /**
     * Returns the structures for one definition of being in a structure. It's always the same object for the same precision, so there is no need to keep it.
     */
    @NotNull
    public static PlayerStructures of(@NotNull StructurePrecision precision) {
        return INSTANCES.get(precision);
    }

    /**
     * Asks the server for the IDs of all structures that exist there, also the ones of mods and data packs. They don't have to be anywhere in the world. Works in every thread.
     *
     * <p>Every call asks the server again, so keep the result. The server ignores a player who asks more than 5 times per second.</p>
     *
     * <p><b>Never wait for the result in the main thread</b> with {@code join()} or {@code get()}, because the answer arrives in that thread, so the game would freeze forever.</p>
     *
     * @return Completes in the main thread of the client. Fails because of a {@link de.keksuccino.persephone.networking.PacketRequestException} if the server doesn't answer within 5 seconds, or right
     *         away if the server doesn't have Persephone or the player is in no world. See {@link RequestType#send(Object)} for more about that.
     */
    @NotNull
    public static CompletableFuture<List<Identifier>> fetchAll() {
        return LevelPackets.fetchStructureIds();
    }

    /**
     * Returns the IDs of all structures the player is in. Works in every thread, and is fast enough for every frame.
     *
     * <p>The first call only asks the server, and returns nothing until the answer is there. So this only works for code that calls it again and again, or while there is a listener. After 10 seconds
     * without a call or a listener, it starts from the beginning.</p>
     *
     * @return Empty if the player is in no structure, and as long as the server didn't tell, see {@link #isKnown()}. The set can't get changed.
     */
    @NotNull
    public Set<Identifier> get() {
        this.use();
        Set<Identifier> current = this.structures.get();
        return (current != null) ? current : Set.of();
    }

    /**
     * Checks if the player is in a structure. Works in every thread, and is fast enough for every frame.
     *
     * <p>The first call only asks the server, and returns FALSE until the answer is there, see {@link #isKnown()}. So this only works for code that calls it again and again, or while there is a
     * listener. After 10 seconds without a call or a listener, it starts from the beginning.</p>
     *
     * @param structure For example {@code minecraft:mansion}.
     */
    public boolean contains(@NotNull Identifier structure) {
        return this.get().contains(structure);
    }

    /**
     * Tells if the server already answered. Only then, an empty result of {@link #get()} really means that the player is in no structure. Works in every thread.
     *
     * <p>Also asks the server like {@link #get()} does, so the first call always returns FALSE if nothing asked before.</p>
     *
     * @return Always FALSE on servers without Persephone, and while the player is in no world.
     */
    public boolean isKnown() {
        this.use();
        return this.structures.get() != null;
    }

    /**
     * Runs with the ID of every structure the player enters. Also runs for the ones the player already is in when the first answer of the server comes, for example after joining a world.
     * {@link #get()} already returns the new state then.
     *
     * <p>Remove the listeners when nobody needs them anymore, because the server has to search for structures as long as there are any.</p>
     */
    @NotNull
    public LevelHook<Identifier> entered() {
        return this.entered;
    }

    /**
     * Runs with the ID of every structure the player leaves, but not when leaving the world. {@link #get()} already returns the new state then.
     *
     * <p>Remove the listeners when nobody needs them anymore, because the server has to search for structures as long as there are any.</p>
     */
    @NotNull
    public LevelHook<Identifier> left() {
        return this.left;
    }

    private void use() {
        LevelTopicClient.INSTANCE.use(this.topic);
    }

    /**
     * Gets called in the main thread every time the server sends the structures.
     */
    void update(@NotNull Collection<Identifier> received) {
        Set<Identifier> previous = this.structures.get();
        Set<Identifier> current = Collections.unmodifiableSet(new LinkedHashSet<>(received));
        this.structures.set(current);
        this.runForMissing(this.left, previous, current, current);
        this.runForMissing(this.entered, current, previous, current);
    }

    /**
     * Runs the hook for everything that is only in the first set.
     *
     * @param latest A listener can leave the world. Then these aren't the structures of the player anymore, and nobody needs to hear about the rest.
     */
    private void runForMissing(@NotNull LevelHook<Identifier> hook, @Nullable Set<Identifier> structures, @Nullable Set<Identifier> others, @NotNull Set<Identifier> latest) {
        if ((structures == null) || !hook.hasListeners()) return;
        for (Identifier structure : structures) {
            if (this.structures.get() != latest) return;
            if ((others == null) || !others.contains(structure)) hook.run(structure);
        }
    }

}
