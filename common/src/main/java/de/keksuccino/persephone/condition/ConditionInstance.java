package de.keksuccino.persephone.condition;

import com.mojang.serialization.Codec;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterList;
import de.keksuccino.persephone.parameter.ParameterProblem;
import de.keksuccino.persephone.parameter.ParameterSentence;
import de.keksuccino.persephone.parameter.ParameterValues;
import de.keksuccino.persephone.parameter.ParameterValuesBuilder;
import de.keksuccino.persephone.placeholder.LocalVariables;
import de.keksuccino.persephone.placeholder.PlaceholderParser;
import de.keksuccino.persephone.placeholder.PlaceholderProblem;
import de.keksuccino.persephone.placeholder.RawValuePlaceholderResolver;
import de.keksuccino.persephone.platform.Services;
import de.keksuccino.persephone.registry.DescribableRegistry;
import de.keksuccino.persephone.util.LogCooldownTracker;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

/**
 * One condition that someone set up: which {@link Condition} gets checked, the values of its parameters, and if it has to be met or not met.
 *
 * <pre>{@code
 * // Persephone's own conditions have ready-made methods in Conditions and ClientConditions
 * ConditionInstance inDesert = Conditions.isPlayerInBiome(Biomes.DESERT);
 * // Everything else that the code can access
 * ConditionInstance notRich = ConditionInstance.builder(MyConditions.HAS_COINS).set(MyConditions.AMOUNT, 50).negated().build();
 * // Conditions of mods that don't have to be installed
 * ConditionInstance questDone = ConditionInstance.of("othermod_is_quest_done", "quest", "dragon").withModId("othermod");
 *
 * if (inDesert.isMet() && notRich.isMet()) buyWater();
 * }</pre>
 *
 * <p>Values can contain placeholders and {@code $$} variables, which get replaced for every check. Like in all texts with placeholders, values must come from your mod, the user or the modpack, and never from strangers, see
 * {@link PlaceholderParser}.</p>
 *
 * <p>If the condition belongs to a mod that isn't installed, the instance keeps everything it knows, so saving it loses nothing, and it works again as soon as the mod is back. Until then, it gets
 * {@linkplain ConditionResult#SKIPPED skipped}. That's different if the mod is there, but doesn't have the condition, for example because it's only for the client and this is a dedicated server. It's never met then. The same counts
 * for instances from {@link #builder(Condition)} if nobody registered the condition.</p>
 *
 * <p>Instances never change, so they work in every thread. Methods like {@link #withValue} return a new one, which still has the same {@linkplain #getIdentifier() identifier}. The conditions themselves can be limited to one thread, see
 * {@link Condition#canRunAsync()}.</p>
 */
public final class ConditionInstance implements ConditionNode {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final long LOG_COOLDOWN_MILLIS = 10_000L;
    private static final LogCooldownTracker LOG_COOLDOWN = new LogCooldownTracker(LOG_COOLDOWN_MILLIS, 256, 100_000L);
    /** The instances that currently count as met in a thread, see {@link #testAssumingMet(BooleanSupplier)}. Only has a set while there are some. */
    private static final ThreadLocal<Set<ConditionInstance>> ASSUMED_MET = new ThreadLocal<>();

    /**
     * How instances look in JSON, NBT and so on: <code>{"condition":"is_player_in_biome","params":{"biome":"minecraft:desert"},"negated":true,"id":"..."}</code>. {@link ConditionGroup#CODEC} explains it.
     */
    public static final Codec<ConditionInstance> CODEC = ConditionCodecs.INSTANCE;

    private final String identifier;
    private final String conditionIdentifier;
    @Nullable
    private final String modId;
    private final boolean negated;
    /** If the code that created the instance had the {@link Condition} itself. Then its mod can't be missing, so a missing registration is a mistake, and must not make the instance count as met. */
    private final boolean conditionExists;
    /** The only thing that gets replaced, because conditions can get registered after something already loaded an instance of them. Always has the same values, only their names can change. */
    private volatile Setup setup;
    /** The context for checks with {@link ConditionContext#DEFAULT}, so checking every frame creates no objects. */
    private final ConditionContext defaultContext = ConditionContext.DEFAULT.withInstance(this);

    /**
     * @param identifier NULL creates a new one.
     * @param params Can have legacy names.
     */
    ConditionInstance(@Nullable String identifier, @NotNull String conditionIdentifier, @Nullable String modId, @NotNull Map<String, String> params, boolean negated) {
        this(identifier, conditionIdentifier, modId, params, negated, false);
    }

    private ConditionInstance(@Nullable String identifier, @NotNull String conditionIdentifier, @Nullable String modId, @NotNull Map<String, String> params, boolean negated, boolean conditionExists) {
        for (String value : params.values()) Objects.requireNonNull(value, "Parameters can't be NULL. Leave them out if they should have their default value.");
        this.identifier = (identifier != null) ? identifier : UUID.randomUUID().toString();
        this.conditionIdentifier = Objects.requireNonNull(conditionIdentifier);
        this.modId = modId;
        this.negated = negated;
        this.conditionExists = conditionExists;
        this.setup = Setup.create(conditionIdentifier, modId, params, conditionExists);
    }

    /**
     * Creates a changed copy for the same condition.
     *
     * @param identifier NULL creates a new one.
     */
    @NotNull
    private ConditionInstance copy(@Nullable String identifier, @Nullable String modId, @NotNull Map<String, String> params, boolean negated) {
        return new ConditionInstance(identifier, this.conditionIdentifier, modId, params, negated, this.conditionExists);
    }

    // ---------------------------------------- Creating ----------------------------------------

    /**
     * Creates an instance with certain values.
     *
     * @param conditionIdentifier The identifier of a {@link Condition}. It can get registered later.
     * @param namesAndValues The name of every parameter, followed by its value. Parameters that are missing here have their default value.
     */
    @NotNull
    public static ConditionInstance of(@NotNull String conditionIdentifier, @NotNull String... namesAndValues) {
        if ((namesAndValues.length % 2) != 0) throw new IllegalArgumentException("Every parameter needs a name and a value");
        Map<String, String> params = new LinkedHashMap<>();
        for (int i = 0; i < namesAndValues.length; i += 2) params.put(namesAndValues[i], namesAndValues[i + 1]);
        return of(conditionIdentifier, params);
    }

    /**
     * Creates an instance with certain values.
     *
     * @param conditionIdentifier The identifier of a {@link Condition}. It can get registered later.
     * @param params The values by the names of their parameters. Parameters that are missing here have their default value. Gets copied.
     */
    @NotNull
    public static ConditionInstance of(@NotNull String conditionIdentifier, @NotNull Map<String, String> params) {
        return new ConditionInstance(null, conditionIdentifier, null, params, false);
    }

    /**
     * Starts an instance with certain values, for conditions whose {@link Condition} and {@link Parameter}s the code can access. Unlike {@link #of(String, String...)}, this fails right away if a parameter doesn't exist.
     *
     * <pre>{@code
     * ConditionInstance rich = ConditionInstance.builder(MyConditions.HAS_COINS).set(MyConditions.AMOUNT, 50).build();
     * }</pre>
     *
     * @param condition Can get registered later, for example if this is a constant. Until then, the instance is never met, also if it's negated.
     */
    @NotNull
    public static Builder builder(@NotNull Condition condition) {
        return new Builder(condition);
    }

    /**
     * Creates an instance with the default values of all parameters. It's always the same, so use it for examples. If someone picks the condition from a list, use {@link #createInitial(Condition)} instead.
     *
     * @see Parameter#getDefaultValue()
     */
    @NotNull
    public static ConditionInstance createDefault(@NotNull Condition condition) {
        return create(condition, Parameter::getDefaultValue);
    }

    /**
     * Creates the instance that someone should start with after picking the condition from a list. Like {@link #createDefault(Condition)}, but its values fit to what exists right now, for example the first server of the server list.
     * Only for the main thread.
     *
     * @see Parameter#getInitialValue()
     */
    @NotNull
    public static ConditionInstance createInitial(@NotNull Condition condition) {
        return create(condition, Parameter::getInitialValue);
    }

    @NotNull
    private static ConditionInstance create(@NotNull Condition condition, @NotNull Function<Parameter, String> valueGetter) {
        Map<String, String> params = new LinkedHashMap<>();
        for (Parameter parameter : ConditionRegistry.getParameters(condition)) {
            if (!parameter.isHidden()) params.put(parameter.getName(), valueGetter.apply(parameter));
        }
        return new ConditionInstance(null, condition.getIdentifier(), null, params, false, true);
    }

    // ---------------------------------------- Condition ----------------------------------------

    /**
     * Stays the same after changing, saving and loading the instance. Conditions that remember something for every instance use it. Only {@link #duplicate()} creates a new one.
     *
     * @return A random one, unless the file has its own.
     */
    @NotNull
    public String getIdentifier() {
        return this.identifier;
    }

    /**
     * Only for instances from other file formats that already have an identifier. There must never be two instances with the same one, so use {@link #duplicate()} for copies.
     *
     * @see #getIdentifier()
     */
    @NotNull
    public ConditionInstance withIdentifier(@NotNull String identifier) {
        return this.copy(Objects.requireNonNull(identifier), this.modId, this.getSetup().values().params, this.negated);
    }

    /**
     * @return The {@link Condition#getIdentifier()} of the condition. If the condition isn't registered, it's the one from the file, which can be a legacy one then.
     */
    @NotNull
    public String getConditionIdentifier() {
        Condition condition = this.getCondition();
        return (condition != null) ? condition.getIdentifier() : this.conditionIdentifier;
    }

    /**
     * @return NULL if there is no such condition, mostly because the mod that it belongs to isn't installed.
     */
    @Nullable
    public Condition getCondition() {
        DescribableRegistry.Registration<Condition> registration = this.getSetup().registration();
        return (registration != null) ? registration.entry() : null;
    }

    /**
     * The mod that the condition belongs to, also if it isn't installed, so user interfaces can tell what's missing.
     *
     * @return NULL if the condition isn't registered, and neither the file nor {@link ConditionRegistry#declareClientOnly} tell the mod.
     */
    @Nullable
    public String getModId() {
        DescribableRegistry.Registration<Condition> registration = this.getSetup().registration();
        if (registration != null) return registration.modId();
        return (this.modId != null) ? this.modId : ConditionRegistry.getClientOnlyMod(this.conditionIdentifier);
    }

    /**
     * Tells which mod the condition belongs to. This only matters while the condition isn't registered: {@link #findProblems()} can tell which mod is missing, and if the mod is there, but doesn't have the condition on this side, the
     * instance is never met instead of getting skipped.
     *
     * @see #getModId()
     */
    @NotNull
    public ConditionInstance withModId(@NotNull String modId) {
        return this.copy(this.identifier, Objects.requireNonNull(modId), this.getSetup().values().params, this.negated);
    }

    /**
     * If the instance is only met while the condition isn't.
     */
    public boolean isNegated() {
        return this.negated;
    }

    /**
     * @see #isNegated()
     */
    @NotNull
    public ConditionInstance withNegated(boolean negated) {
        return (this.negated != negated) ? this.copy(this.identifier, this.modId, this.getSetup().values().params, negated) : this;
    }

    /**
     * Turns {@link #isNegated()} around.
     */
    @NotNull
    public ConditionInstance negate() {
        return this.withNegated(!this.negated);
    }

    // ---------------------------------------- Values ----------------------------------------

    /**
     * @return A copy of all values like the user entered them, so with placeholders. Only has the parameters that have a value.
     */
    @NotNull
    public ParameterValues getValues() {
        return new ParameterValues(this.getSetup().values().params);
    }

    /**
     * @param parameterName Can be a legacy name.
     * @return The value like the user entered it, so with placeholders, or NULL if there is none.
     */
    @Nullable
    public String getValue(@NotNull String parameterName) {
        Setup setup = this.getSetup();
        return setup.values().getValue(setup.toRealName(parameterName));
    }

    /**
     * @param parameterName Can be a legacy name.
     * @param value Can have placeholders and {@code $$} variables. NULL removes the value, so the parameter has its default value.
     */
    @NotNull
    public ConditionInstance withValue(@NotNull String parameterName, @Nullable String value) {
        Setup setup = this.getSetup();
        Map<String, String> params = new LinkedHashMap<>(setup.values().params);
        if (value != null) {
            params.put(setup.toRealName(parameterName), value);
        } else {
            params.remove(setup.toRealName(parameterName));
        }
        return this.withValues(params);
    }

    /**
     * Replaces all values.
     *
     * @param params The values by the names of their parameters. Gets copied.
     */
    @NotNull
    public ConditionInstance withValues(@NotNull Map<String, String> params) {
        return this.copy(this.identifier, this.modId, params, this.negated);
    }

    /**
     * Looks for the condition again after every registration. Two threads can do that at the same time, which is no problem, because both get the same result.
     */
    @NotNull
    private Setup getSetup() {
        Setup current = this.setup;
        if (current.registryRevision() != ConditionRegistry.getRevision()) {
            current = Setup.create(this.conditionIdentifier, this.modId, current.values().params, this.conditionExists);
            this.setup = current;
        }
        return current;
    }

    // ---------------------------------------- Checking ----------------------------------------

    @Override
    @NotNull
    public ConditionResult check(@NotNull ConditionContext context) {
        return this.check(context, ConditionResult.MET);
    }

    /**
     * @param assumedResult The result while this instance is in a {@link #testAssumingMet}.
     */
    @NotNull
    ConditionResult check(@NotNull ConditionContext context, @NotNull ConditionResult assumedResult) {
        Set<ConditionInstance> assumedMet = ASSUMED_MET.get();
        if ((assumedMet != null) && assumedMet.contains(this)) return assumedResult;
        Setup setup = this.getSetup();
        if (setup.registration() == null) {
            ConditionRegistry.reportUnknownCondition(this.conditionIdentifier, this.getModId());
            return setup.resultIfUnknown();
        }
        Condition condition = setup.registration().entry();
        if (!condition.canCheck(context)) return ConditionResult.NOT_MET;
        try {
            ConditionContext ownContext = (context == ConditionContext.DEFAULT) ? this.defaultContext : context.withInstance(this);
            ParameterValues values = setup.replacePlaceholders(context.getVariables());
            // The opposite of an assumed result, so the outermost group isn't met because of something that nobody knows yet
            if (condition.isLoading(values, ownContext)) return ConditionResult.of(assumedResult == ConditionResult.NOT_MET);
            return ConditionResult.of(condition.isMet(values, ownContext) != this.negated);
        } catch (Exception ex) {
            // Not the message, because it can be different every time
            if (LOG_COOLDOWN.tryAcquire(condition.getIdentifier() + ex.getClass().getName(), System.currentTimeMillis())) LOGGER.error("[PERSEPHONE] Failed to check the condition '{}'!", condition.getIdentifier(), ex);
            return ConditionResult.NOT_MET;
        }
    }

    /**
     * Runs code while this instance counts as met in the current thread, no matter if it's negated. In groups that only work with conditions that aren't met, it counts as not met, so it never stands in the way.
     *
     * <p>Needed for conditions that depend on something that itself needs this condition, like "the button is hovered" as condition for showing the same button. Checking the instance again in there would never end:</p>
     * <pre>{@code
     * // In Condition#isMet
     * ConditionInstance instance = context.getInstance();
     * boolean visible = (instance != null) ? instance.testAssumingMet(button::isVisible) : button.isVisible();
     * return visible && button.isMouseOver();
     * }</pre>
     *
     * @param test Runs right now.
     * @return The result of the test.
     */
    public boolean testAssumingMet(@NotNull BooleanSupplier test) {
        Set<ConditionInstance> assumedMet = ASSUMED_MET.get();
        if (assumedMet == null) {
            assumedMet = Collections.newSetFromMap(new IdentityHashMap<>());
            ASSUMED_MET.set(assumedMet);
        }
        boolean added = assumedMet.add(this);
        try {
            return test.getAsBoolean();
        } finally {
            if (added) assumedMet.remove(this);
            if (assumedMet.isEmpty()) ASSUMED_MET.remove();
        }
    }

    /**
     * If the current thread is in a {@link #testAssumingMet}, no matter of which instance. Results from in there are only right in there.
     */
    static boolean isAssuming() {
        return ASSUMED_MET.get() != null;
    }

    @Override
    public boolean hasSideEffects() {
        Condition condition = this.getCondition();
        return (condition != null) && condition.hasSideEffects();
    }

    // ---------------------------------------- Information ----------------------------------------

    @Override
    @NotNull
    public List<ConditionProblem> findProblems() {
        List<ConditionProblem> problems = new ArrayList<>();
        DescribableRegistry.Registration<Condition> registration = this.getSetup().registration();
        if (registration == null) {
            problems.add(new ConditionProblem(ConditionProblem.Type.UNKNOWN_CONDITION, this, null, null));
            return problems;
        }
        ParameterValues values = this.getValues();
        for (ParameterProblem problem : registration.parameters().findProblems(values, PlaceholderParser::containsPlaceholders)) {
            ConditionProblem.Type type = (problem.type() == ParameterProblem.Type.MISSING) ? ConditionProblem.Type.MISSING_PARAMETER : ConditionProblem.Type.INVALID_PARAMETER;
            problems.add(new ConditionProblem(type, this, problem.parameter().getName(), null));
        }
        values.params.forEach((name, value) -> {
            if (registration.parameters().get(name) == null) problems.add(new ConditionProblem(ConditionProblem.Type.UNKNOWN_PARAMETER, this, name, null));
            for (PlaceholderProblem problem : PlaceholderParser.findProblems(value)) problems.add(new ConditionProblem(ConditionProblem.Type.PLACEHOLDER, this, name, problem));
        });
        return problems;
    }

    /**
     * What the instance checks in one line, which can have a slot for every parameter. {@link #getDisplayText()} already has the values in it.
     *
     * @see Condition#getSentence(boolean)
     */
    @NotNull
    public ParameterSentence getSentence() {
        Condition condition = this.getCondition();
        return (condition != null) ? condition.getSentence(this.negated) : ParameterSentence.of(this.conditionIdentifier, ParameterList.EMPTY);
    }

    /**
     * What the instance checks as one line of text in the current language, for lists and logs, for example {@code minecraft:pig is not within 10 blocks}. Values can have placeholders in them.
     */
    @NotNull
    public String getDisplayText() {
        Setup setup = this.getSetup();
        return this.getSentence().format((setup.registration() != null) ? setup.registration().parameters() : ParameterList.EMPTY, setup.values());
    }

    @Override
    public boolean hasSameContent(@NotNull ConditionNode other) {
        return (other instanceof ConditionInstance instance) && (this.negated == instance.negated) && this.getConditionIdentifier().equals(instance.getConditionIdentifier()) && this.getSetup().values().params.equals(instance.getSetup().values().params);
    }

    @Override
    @NotNull
    public ConditionInstance duplicate() {
        return this.copy(null, this.modId, this.getSetup().values().params, this.negated);
    }

    /**
     * If everything is the same, including the {@linkplain #getIdentifier() identifier}. Use {@link #hasSameContent(ConditionNode)} to ignore that.
     */
    @Override
    public boolean equals(Object other) {
        return (this == other) || ((other instanceof ConditionInstance instance) && this.identifier.equals(instance.identifier) && this.hasSameContent(instance));
    }

    /**
     * Only uses the identifier, because everything else can look different after registering the condition.
     */
    @Override
    public int hashCode() {
        return this.identifier.hashCode();
    }

    @Override
    @NotNull
    public String toString() {
        return (this.negated ? "not " : "") + this.getConditionIdentifier() + this.getSetup().values().params;
    }

    /**
     * Parameters that never get set have their default value.
     */
    public static final class Builder extends ParameterValuesBuilder<Builder> {

        private final Condition condition;
        private boolean negated = false;

        private Builder(@NotNull Condition condition) {
            super(condition.toString(), ConditionRegistry.getParameters(condition));
            this.condition = condition;
        }

        @Override
        @NotNull
        protected Builder self() {
            return this;
        }

        /**
         * Makes the instance only met while the condition isn't, see {@link ConditionInstance#isNegated()}.
         */
        @NotNull
        public Builder negated() {
            this.negated = true;
            return this;
        }

        /**
         * @return A new instance every time, with its own {@linkplain ConditionInstance#getIdentifier() identifier}.
         */
        @NotNull
        public ConditionInstance build() {
            return new ConditionInstance(null, this.condition.getIdentifier(), null, this.getValues(), this.negated, true);
        }

    }

    /**
     * The condition with its values, prepared for fast checks. The values never get changed.
     *
     * @param registryRevision The {@link ConditionRegistry#getRevision()} from when the condition got looked up.
     * @param registration NULL if there is no such condition.
     * @param values By the real names of their parameters if the condition is known, and like in the file otherwise.
     * @param slots One for every value.
     * @param resultIfUnknown The result while there is no such condition.
     */
    private record Setup(long registryRevision, @Nullable DescribableRegistry.Registration<Condition> registration, @NotNull ParameterValues values, @NotNull ValueSlot[] slots, @NotNull ConditionResult resultIfUnknown) {

        @NotNull
        private static Setup create(@NotNull String conditionIdentifier, @Nullable String modId, @NotNull Map<String, String> params, boolean conditionExists) {
            // Read before looking up the condition, so a registration that happens in between leads to another lookup
            long registryRevision = ConditionRegistry.getRevision();
            DescribableRegistry.Registration<Condition> registration = ConditionRegistry.getRegistration(conditionIdentifier);
            ParameterValues values = new ParameterValues((registration != null) ? registration.parameters().toRealNames(params) : params);
            ValueSlot[] slots = values.params.entrySet().stream().map(param -> new ValueSlot(param.getKey(), param.getValue(), new RawValuePlaceholderResolver())).toArray(ValueSlot[]::new);
            boolean exists = (registration != null) || conditionExists || (ConditionRegistry.getClientOnlyMod(conditionIdentifier) != null);
            boolean missingMod = !exists && ((modId == null) || !Services.PLATFORM.isModLoaded(modId));
            return new Setup(registryRevision, registration, values, slots, missingMod ? ConditionResult.SKIPPED : ConditionResult.NOT_MET);
        }

        @NotNull
        private String toRealName(@NotNull String parameterName) {
            Parameter parameter = (this.registration != null) ? this.registration.parameters().get(parameterName) : null;
            return (parameter != null) ? parameter.getName() : parameterName;
        }

        /**
         * @return The same object every time if no value has something to replace.
         */
        @NotNull
        private ParameterValues replacePlaceholders(@NotNull LocalVariables variables) {
            ParameterValues replaced = this.values;
            for (ValueSlot slot : this.slots) {
                String value = slot.resolver().resolve(slot.value(), variables);
                if (value.equals(slot.value())) continue;
                if (replaced == this.values) replaced = new ParameterValues(this.values.params);
                replaced.params.put(slot.name(), value);
            }
            return replaced;
        }

    }

    private record ValueSlot(@NotNull String name, @NotNull String value, @NotNull RawValuePlaceholderResolver resolver) {
    }

}
