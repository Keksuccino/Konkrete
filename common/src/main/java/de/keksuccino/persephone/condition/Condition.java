package de.keksuccino.persephone.condition;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterSentence;
import de.keksuccino.persephone.parameter.ParameterValues;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.registry.Configurable;
import de.keksuccino.persephone.text.Translations;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;

/**
 * A kind of check that people can use in their setups, for example if it rains or if a player is in a certain biome. It only knows how to check something. What exactly gets checked stands in a {@link ConditionInstance}, which has
 * the values of the parameters.
 *
 * <p>Simple conditions only need a {@link SimpleCondition}, and {@link LocalizedCondition} is the best base for classes. Register them once while the game starts:</p>
 * <pre>{@code
 * private static final Parameter AMOUNT = Parameter.builder("amount", ParameterType.INTEGER).min(1).defaultValue("10").build();
 *
 * ConditionRegistry.register("mymod", SimpleCondition.forPlayer("mymod_has_coins", MyConditions::hasCoins)
 *         .parameter(AMOUNT)
 *         .localizationKey("mymod.conditions.has_coins")
 *         .build());
 *
 * private static boolean hasCoins(Player player, ParameterValues values) {
 *     // NULL if the user entered something that isn't a number
 *     Integer amount = values.getValidInt(AMOUNT);
 *     return (amount != null) && (getCoins(player) >= amount);
 * }
 * }</pre>
 *
 * <p>Conditions can get checked in every frame and in many threads, so everything here has to be fast and thread-safe, or limited to the main thread with {@link #canRunAsync()}.</p>
 *
 * <p>People save the identifiers and parameter names of conditions in their files. They can only change if the old ones become {@linkplain #getLegacyIdentifiers() legacy identifiers} and {@linkplain Parameter#getLegacyNames() legacy names}.</p>
 */
public abstract class Condition extends Configurable {

    private static final String NEGATED_SENTENCE_KEY = "persephone.conditions.negated_sentence";

    /**
     * @param id See {@link #getIdentifier()}.
     */
    protected Condition(@NotNull String id) {
        super("condition", id);
    }

    // ---------------------------------------- Checking ----------------------------------------

    /**
     * Checks if the condition is met right now. Never asks if the condition is negated, because {@link ConditionInstance} takes care of that.
     *
     * <ul>
     *     <li><b>Never wait for files, the web or a server in here</b>, or the game freezes until they answer. Load them in the background, and let {@link #isLoading} return true until the value is there.</li>
     *     <li>Return false if there is nothing to check, for example outside of worlds, or if the user entered something that makes no sense. {@link ParameterValues#getValidInt} and similar methods tell if that's the case.</li>
     *     <li>An exception counts as not met, also for negated conditions, and gets logged.</li>
     *     <li>Ask the context for the player and the level instead of the game, because servers check conditions for all of their players, see {@link ConditionContext#getPlayer()}.</li>
     * </ul>
     *
     * @param values The values of the parameters. Placeholders and {@code $$} variables in them are already replaced, and {@code &} formatting codes stay the way they are. Don't change them, because every check can get the same
     *               object.
     */
    public abstract boolean isMet(@NotNull ParameterValues values, @NotNull ConditionContext context);

    /**
     * If the condition still has to wait until it can tell something, for example for the first answer of a website. As long as this returns true, {@link #isMet} doesn't get called, and the condition isn't met, also if it's negated.
     * Otherwise, something like "the server is not online" would be met for a moment, although nobody knows that yet.
     *
     * <p>Gets called before every check with the same values, so it has to be just as fast as {@link #isMet}, and it has to start loading the value if nothing did that yet. Values that are too old to trust them are a reason for waiting
     * too. If the value will never come, return false, and also return false in {@link #isMet}.</p>
     */
    public boolean isLoading(@NotNull ParameterValues values, @NotNull ConditionContext context) {
        return false;
    }

    /**
     * If checking the condition changes something, like for a condition that is only met the first time. Everything that only looks at conditions, like a user interface that shows which ones are met right now, must not check these.
     */
    public boolean hasSideEffects() {
        return false;
    }

    /**
     * Where the condition works. Outside of these places, it's never met. This only informs the user, so the condition still gets checked everywhere.
     *
     * @return At least one place, and always the same ones.
     */
    @Override
    @NotNull
    public abstract List<Availability> getAvailability();

    /**
     * If the condition works in every thread, which is true by default. <b>Return false if it reads anything from the world, the player, entities or screens</b>, because that is only safe in the thread they belong to. In all other
     * threads, it's never met then, also if it's negated.
     *
     * <p>That thread is the render thread of the client or the server thread, depending on the player and the level of the context. See {@link ConditionContext#isOnOwnThread()}.</p>
     */
    @Override
    public boolean canRunAsync() {
        return true;
    }

    /**
     * Return true if the condition only works on the client, like everything about the window, the keyboard and screens. It's never met for players of a server then, also if it's negated.<br>
     * Classes of the client crash dedicated servers as soon as they get loaded, so it's better to never register such a condition there.
     */
    @Override
    public boolean isClientOnly() {
        return false;
    }

    /**
     * If the condition can get checked in the current thread and for the player and the level of the context. {@link ConditionInstance} does this on its own, so only code that calls {@link #isMet} itself has to do it too. The first
     * time it returns false, that gets logged and reported to the listeners of {@link ConditionRegistry#addSkipListener}.
     */
    public final boolean canCheck(@NotNull ConditionContext context) {
        boolean wrongSide = this.isClientOnly() && !context.isClientSide();
        return this.checkRunnable(wrongSide, !wrongSide && !this.canRunAsync() && !context.isOnOwnThread());
    }

    /**
     * Tells the listeners of {@link ConditionRegistry#addSkipListener}.
     */
    @Override
    protected final void onSkipped() {
        ConditionRegistry.notifySkipListeners(this);
    }

    // ---------------------------------------- Texts ----------------------------------------

    /**
     * Shows in one line what the condition checks, for example {@code {entity} is within {radius} blocks}. User interfaces can use it for their lists. See {@link ParameterSentence} for the syntax.
     *
     * @return NULL if there is none. {@link #getSentence(boolean)} then uses the name and the parameters.
     */
    @Nullable
    public String getSentenceText() {
        return null;
    }

    /**
     * The sentence for the opposite, because every language puts the "not" somewhere else. The words that negate it stand in brackets, so user interfaces can highlight them, for example
     * {@code {entity} is [not] within {radius} blocks}.
     *
     * @return NULL if there is none. {@link #getSentence(boolean)} then puts a "not" in front of the normal sentence.
     */
    @Nullable
    public String getNegatedSentenceText() {
        return null;
    }

    /**
     * Returns the sentence that user interfaces can show for the condition, which always exists. It follows the language of the game, so don't keep it.
     */
    @NotNull
    public final ParameterSentence getSentence(boolean negated) {
        String negatedSentence = negated ? this.getNegatedSentenceText() : null;
        if (negatedSentence != null) return this.parseSentence(negatedSentence);
        String sentence = this.getSentenceText();
        ParameterSentence normal = (sentence != null) ? this.parseSentence(sentence) : ParameterSentence.of(this.getDisplayName(), ConditionRegistry.getParameters(this));
        if (!negated) return normal;
        String prefix = Translations.find(NEGATED_SENTENCE_KEY);
        return normal.withPrefix(ParameterSentence.parse((prefix != null) ? prefix : "[Not:] "));
    }

    @NotNull
    private ParameterSentence parseSentence(@NotNull String text) {
        ParameterSentence sentence = ParameterSentence.parse(text);
        ConditionRegistry.reportUnknownSlots(this, sentence);
        return sentence;
    }

}
