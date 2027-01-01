package de.keksuccino.persephone.condition;

import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import de.keksuccino.persephone.properties.PropertyCodec;
import de.keksuccino.persephone.text.Translations;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Multiple conditions that act like one. This is what setups of users should use, also if they only need a single condition, because groups can contain other groups, which makes things like
 * {@code (A and B) or (C and D)} possible.
 *
 * <pre>{@code
 * private ConditionGroup conditions = ConditionGroup.allOf(
 *         ConditionInstance.of("is_world_loaded"),
 *         ConditionGroup.anyOf(ConditionInstance.of("is_raining"), ConditionInstance.of("is_snowing"))
 * );
 *
 * // In every frame or tick
 * if (this.conditions.isMet()) drawUmbrella();
 * // Saving and loading
 * String json = this.conditions.toJson();
 * this.conditions = ConditionGroup.fromJson(json);
 * }</pre>
 *
 * <p>The conditions get checked in their order, and only until the result is clear. So cheap ones should come first.</p>
 *
 * <p><b>Groups never change</b>, so they can be default values and constants, and work in every thread. Methods like {@link #with(ConditionNode)} return a new group, which shares everything that stayed the same with the old one. An
 * editor only has to keep the outermost group, and can change something deep inside of it with {@link #replace}:</p>
 * <pre>{@code
 * this.conditions = this.conditions.replace(innerGroup, innerGroup.with(newInstance));
 * }</pre>
 */
public final class ConditionGroup implements ConditionNode {

    private static final Logger LOGGER = LogManager.getLogger();

    /** How many groups can be inside of each other. Without a limit, broken or malicious files could crash the game. */
    public static final int MAX_DEPTH = 32;

    /** Has no conditions, so there is nothing to check, and it counts as met. The best default value for everything with conditions. */
    public static final ConditionGroup EMPTY = new ConditionGroup(Mode.ALL, null, List.of());

    /**
     * Reads and writes groups as JSON, NBT and so on, also as a part of bigger codecs:
     * <pre>{@code
     * {
     *   "mode": "all",
     *   "conditions": [
     *     { "condition": "is_player_in_biome", "params": { "biome": "minecraft:desert" } },
     *     { "condition": "is_raining", "negated": true },
     *     { "mode": "any", "conditions": [ ... ] }
     *   ]
     * }
     * }</pre>
     *
     * <ul>
     *     <li>{@code mode} is {@code all}, {@code any} or {@code none}, and {@code all} if it's missing.</li>
     *     <li>{@code name} is the {@link #getName()} of a group, and doesn't have to exist.</li>
     *     <li>{@code params} has the values of the parameters as texts. They can also be numbers, and booleans in JSON. Without them, the condition uses its default values.</li>
     *     <li>{@code mod} is the mod that the condition belongs to, see {@link ConditionInstance#getModId()}. It's only needed to tell people what's missing, so nobody has to write it by hand.</li>
     *     <li>{@code id} is the {@link ConditionInstance#getIdentifier()}. People only have to write it by hand for conditions that remember something, like {@code once_per_session}. Without it, they forget everything as soon as the file
     *     gets loaded again.</li>
     * </ul>
     *
     * <p>Instead of a group, there can also be a single condition or a list of them, which then all have to be met. Saving always writes the whole group. Unknown fields get ignored with a warning in the log.</p>
     */
    public static final Codec<ConditionGroup> CODEC = ConditionCodecs.ROOT;

    /**
     * Saves groups as JSON in a {@link de.keksuccino.persephone.properties.Property}. If the JSON is broken, that gets logged, and the property keeps its default value.
     */
    public static final PropertyCodec<ConditionGroup> PROPERTY_CODEC = PropertyCodec.of(ConditionGroup::tryFromJson, ConditionGroup::toJson);

    private final Mode mode;
    @Nullable
    private final String name;
    private final List<ConditionNode> nodes;
    /** How many groups are inside of each other, at least 1 for this one. */
    private final int depth;

    private ConditionGroup(@NotNull Mode mode, @Nullable String name, @NotNull List<? extends ConditionNode> nodes) {
        this.mode = Objects.requireNonNull(mode);
        this.name = name;
        this.nodes = List.copyOf(nodes);
        int deepest = 0;
        for (ConditionNode node : this.nodes) {
            if (node instanceof ConditionGroup group) deepest = Math.max(deepest, group.depth);
        }
        this.depth = deepest + 1;
        if (this.depth > MAX_DEPTH) throw new IllegalArgumentException("There can't be more than " + MAX_DEPTH + " groups inside of each other");
    }

    /**
     * @param nodes Gets copied.
     * @throws IllegalArgumentException If there are more than {@link #MAX_DEPTH} groups inside of each other. Everything else that creates groups does the same.
     */
    @NotNull
    public static ConditionGroup of(@NotNull Mode mode, @NotNull List<? extends ConditionNode> nodes) {
        return new ConditionGroup(mode, null, nodes);
    }

    @NotNull
    public static ConditionGroup allOf(@NotNull ConditionNode... nodes) {
        return of(Mode.ALL, List.of(nodes));
    }

    @NotNull
    public static ConditionGroup anyOf(@NotNull ConditionNode... nodes) {
        return of(Mode.ANY, List.of(nodes));
    }

    @NotNull
    public static ConditionGroup noneOf(@NotNull ConditionNode... nodes) {
        return of(Mode.NONE, List.of(nodes));
    }

    // ---------------------------------------- Checking ----------------------------------------

    @Override
    @NotNull
    public ConditionResult check(@NotNull ConditionContext context) {
        return this.check(context, ConditionResult.MET);
    }

    /**
     * @param assumedResult What instances return that are in a {@link ConditionInstance#testAssumingMet}. It has to help the outermost group to be met, so it turns around in every group that needs conditions that aren't met.
     */
    @NotNull
    private ConditionResult check(@NotNull ConditionContext context, @NotNull ConditionResult assumedResult) {
        // The first condition with this result decides the result of the whole group
        ConditionResult deciding = (this.mode == Mode.ALL) ? ConditionResult.NOT_MET : ConditionResult.MET;
        ConditionResult assumedInNodes = (this.mode == Mode.NONE) ? ConditionResult.of(assumedResult == ConditionResult.NOT_MET) : assumedResult;
        boolean checked = false;
        for (ConditionNode node : this.nodes) {
            ConditionResult result = switch (node) {
                case ConditionInstance instance -> instance.check(context, assumedInNodes);
                case ConditionGroup group -> group.check(context, assumedInNodes);
            };
            if (result == deciding) return ConditionResult.of(this.mode == Mode.ANY);
            if (result != ConditionResult.SKIPPED) checked = true;
        }
        return checked ? ConditionResult.of(this.mode != Mode.ANY) : ConditionResult.SKIPPED;
    }

    @Override
    public boolean hasSideEffects() {
        for (ConditionNode node : this.nodes) {
            if (node.hasSideEffects()) return true;
        }
        return false;
    }

    // ---------------------------------------- Settings ----------------------------------------

    @NotNull
    public Mode getMode() {
        return this.mode;
    }

    @NotNull
    public ConditionGroup withMode(@NotNull Mode mode) {
        return new ConditionGroup(mode, this.name, this.nodes);
    }

    /**
     * A name that the user gave the group, so they find it again. Changes nothing about what the group does.
     */
    @Nullable
    public String getName() {
        return this.name;
    }

    /**
     * @see #getName()
     */
    @NotNull
    public ConditionGroup withName(@Nullable String name) {
        return new ConditionGroup(this.mode, name, this.nodes);
    }

    // ---------------------------------------- Content ----------------------------------------

    /**
     * @return The conditions and groups that are directly in this group. The list can't get changed.
     */
    @NotNull
    public List<ConditionNode> getNodes() {
        return this.nodes;
    }

    /**
     * Replaces everything in the group, for example to change the order.
     *
     * @param nodes Gets copied.
     */
    @NotNull
    public ConditionGroup withNodes(@NotNull List<? extends ConditionNode> nodes) {
        return new ConditionGroup(this.mode, this.name, nodes);
    }

    /**
     * Adds a condition or group at the end.
     */
    @NotNull
    public ConditionGroup with(@NotNull ConditionNode node) {
        return this.with(this.nodes.size(), node);
    }

    /**
     * Adds a condition or group at a certain position.
     *
     * @throws IndexOutOfBoundsException If the index is negative or higher than the number of nodes.
     */
    @NotNull
    public ConditionGroup with(int index, @NotNull ConditionNode node) {
        List<ConditionNode> changed = new ArrayList<>(this.nodes);
        changed.add(index, node);
        return this.withNodes(changed);
    }

    /**
     * Removes a condition or group, also if it's in one of the groups in this group.
     *
     * @param node Has to be the same object that is in there, because there can be multiple nodes with the same content.
     * @return The same group if the node isn't in there.
     */
    @NotNull
    public ConditionGroup without(@NotNull ConditionNode node) {
        return this.replaceOrRemove(node, null);
    }

    /**
     * Puts a condition or group at the place of another one, also if that one is in one of the groups in this group.
     *
     * @param oldNode Has to be the same object that is in there, because there can be multiple nodes with the same content.
     * @return The same group if the old node isn't in there.
     */
    @NotNull
    public ConditionGroup replace(@NotNull ConditionNode oldNode, @NotNull ConditionNode newNode) {
        return this.replaceOrRemove(oldNode, Objects.requireNonNull(newNode));
    }

    /**
     * @param newNode NULL removes the old one.
     */
    @NotNull
    private ConditionGroup replaceOrRemove(@NotNull ConditionNode oldNode, @Nullable ConditionNode newNode) {
        for (int i = 0; i < this.nodes.size(); i++) {
            ConditionNode node = this.nodes.get(i);
            ConditionNode changedNode = node;
            if (node == oldNode) {
                changedNode = newNode;
            } else if (node instanceof ConditionGroup group) {
                changedNode = group.replaceOrRemove(oldNode, newNode);
            }
            if (changedNode == node) continue;
            List<ConditionNode> changed = new ArrayList<>(this.nodes);
            if (changedNode != null) {
                changed.set(i, changedNode);
            } else {
                changed.remove(i);
            }
            return this.withNodes(changed);
        }
        return this;
    }

    public boolean isEmpty() {
        return this.nodes.isEmpty();
    }

    /**
     * If the condition or group is in this group, also if it's in one of its groups. Looks for the same object, like {@link #replace}.
     */
    public boolean contains(@NotNull ConditionNode node) {
        return this.findParent(node) != null;
    }

    /**
     * Finds the group that a condition or group is directly in. Looks in this group and in all of its groups, for the same object like {@link #replace}.
     */
    @Nullable
    public ConditionGroup findParent(@NotNull ConditionNode node) {
        for (ConditionNode child : this.nodes) {
            if (child == node) return this;
            ConditionGroup parent = (child instanceof ConditionGroup group) ? group.findParent(node) : null;
            if (parent != null) return parent;
        }
        return null;
    }

    /**
     * @return A new list with all conditions in this group, also the ones in its groups.
     */
    @NotNull
    public List<ConditionInstance> getAllInstances() {
        List<ConditionInstance> instances = new ArrayList<>();
        this.collectInstances(instances);
        return instances;
    }

    private void collectInstances(@NotNull List<ConditionInstance> target) {
        for (ConditionNode node : this.nodes) {
            switch (node) {
                case ConditionInstance instance -> target.add(instance);
                case ConditionGroup group -> group.collectInstances(target);
            }
        }
    }

    // ---------------------------------------- Information ----------------------------------------

    @Override
    @NotNull
    public List<ConditionProblem> findProblems() {
        List<ConditionProblem> problems = new ArrayList<>();
        for (ConditionInstance instance : this.getAllInstances()) problems.addAll(instance.findProblems());
        return problems;
    }

    @Override
    public boolean hasSameContent(@NotNull ConditionNode other) {
        if (this == other) return true;
        if (!(other instanceof ConditionGroup group) || (this.mode != group.mode) || (this.nodes.size() != group.nodes.size())) return false;
        for (int i = 0; i < this.nodes.size(); i++) {
            if (!this.nodes.get(i).hasSameContent(group.nodes.get(i))) return false;
        }
        return true;
    }

    @Override
    @NotNull
    public ConditionGroup duplicate() {
        return this.withNodes(this.nodes.stream().map(ConditionNode::duplicate).toList());
    }

    /**
     * If everything is the same, including the name and the identifiers of all instances.
     */
    @Override
    public boolean equals(Object other) {
        return (this == other) || ((other instanceof ConditionGroup group) && (this.mode == group.mode) && Objects.equals(this.name, group.name) && this.nodes.equals(group.nodes));
    }

    @Override
    public int hashCode() {
        return Objects.hash(this.mode, this.name, this.nodes);
    }

    @Override
    @NotNull
    public String toString() {
        return this.mode.getIdentifier() + this.nodes;
    }

    // ---------------------------------------- Saving ----------------------------------------

    /**
     * Writes the group as JSON in a single line, see {@link #CODEC}.
     */
    @NotNull
    public String toJson() {
        return CODEC.encodeStart(JsonOps.INSTANCE, this).getOrThrow().toString();
    }

    /**
     * Reads a group from JSON, see {@link #CODEC}. Conditions that don't exist are no error, see {@link ConditionInstance}.
     *
     * @throws IllegalArgumentException If the JSON isn't valid, or if it has something else in it than conditions.
     */
    @NotNull
    public static ConditionGroup fromJson(@NotNull String json) {
        JsonElement element;
        try {
            element = JsonParser.parseString(json);
        } catch (JsonParseException ex) {
            throw new IllegalArgumentException("The conditions are no valid JSON", ex);
        }
        return CODEC.parse(JsonOps.INSTANCE, element).getOrThrow(error -> new IllegalArgumentException("The conditions can't be read: " + error));
    }

    @Nullable
    private static ConditionGroup tryFromJson(@NotNull String json) {
        try {
            return fromJson(json);
        } catch (IllegalArgumentException ex) {
            LOGGER.error("[PERSEPHONE] Failed to load conditions: {}", json, ex);
            return null;
        }
    }

    /**
     * Which conditions of a group have to be met.
     */
    public enum Mode {

        /** All of them. */
        ALL,
        /** At least one of them. */
        ANY,
        /** Not a single one of them. */
        NONE;

        private final String identifier = this.name().toLowerCase(Locale.ROOT);

        /**
         * What stands in files.
         */
        @NotNull
        public String getIdentifier() {
            return this.identifier;
        }

        /**
         * The localized name.
         */
        @NotNull
        public String getDisplayName() {
            return Translations.getName("persephone.conditions.group_mode." + this.identifier + ".name", this.identifier);
        }

        /**
         * A sentence that explains the mode.
         */
        @Nullable
        public String getDescription() {
            return Translations.find("persephone.conditions.group_mode." + this.identifier + ".desc");
        }

    }

}
