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
 * After leaving a structure, it still counts for one or two seconds, so walking along its border doesn't make it switch all the time.</p>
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

    @NotNull
    public static PlayerStructures of(@NotNull StructurePrecision precision) {
        return INSTANCES.get(precision);
    }

    /**
     * Asks the server for the IDs of all structures that exist there, also the ones of mods and data packs. They don't have to be anywhere in the world.
     *
     * @return See {@link RequestType#send(Object)}.
     */
    @NotNull
    public static CompletableFuture<List<Identifier>> fetchAll() {
        return LevelPackets.fetchStructureIds();
    }

    /**
     * Works in every thread.
     *
     * @return The IDs of all structures the player is in. Empty if the server doesn't tell them. The set can't get changed.
     */
    @NotNull
    public Set<Identifier> get() {
        this.use();
        Set<Identifier> current = this.structures.get();
        return (current != null) ? current : Set.of();
    }

    /**
     * Works in every thread.
     *
     * @param structure For example {@code minecraft:mansion}.
     */
    public boolean contains(@NotNull Identifier structure) {
        return this.get().contains(structure);
    }

    /**
     * Works in every thread.
     *
     * @return If the server already told in which structures the player is. Always FALSE on servers without Persephone.
     */
    public boolean isKnown() {
        this.use();
        return this.structures.get() != null;
    }

    /**
     * Runs with the ID of every structure the player enters, also of the ones the player already is in when joining a world. {@link #get()} already returns the new state then.
     */
    @NotNull
    public LevelHook<Identifier> entered() {
        return this.entered;
    }

    /**
     * Runs with the ID of every structure the player leaves, but not when leaving the world. {@link #get()} already returns the new state then.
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
        runForMissing(this.left, previous, current);
        runForMissing(this.entered, current, previous);
    }

    /**
     * Runs the hook for everything that is only in the first set.
     */
    private static void runForMissing(@NotNull LevelHook<Identifier> hook, @Nullable Set<Identifier> structures, @Nullable Set<Identifier> others) {
        if ((structures == null) || !hook.hasListeners()) return;
        for (Identifier structure : structures) {
            if ((others == null) || !others.contains(structure)) hook.run(structure);
        }
    }

}
