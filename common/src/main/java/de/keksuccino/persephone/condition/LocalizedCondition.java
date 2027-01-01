package de.keksuccino.persephone.condition;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.registry.Category;
import de.keksuccino.persephone.text.Translations;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * A condition with its texts in language files. All of them start with the localization key of the condition:
 *
 * <ul>
 *     <li>{@code .name}: The name. Without it, the name is a readable version of the identifier.</li>
 *     <li>{@code .desc}: The description, which doesn't have to exist.</li>
 *     <li>{@code .sentence} and {@code .negated_sentence}: See {@link #getSentenceText()} and {@link #getNegatedSentenceText()}. They don't have to exist.</li>
 *     <li>{@code .params.} and the name of a parameter: The texts of that parameter, see {@link Parameter.Builder#localizationKey(String)}. Parameters with an own key keep it.</li>
 * </ul>
 *
 * <pre>{@code
 * public class HasCoinsCondition extends LocalizedCondition {
 *
 *     private static final Parameter AMOUNT = Parameter.builder("amount", ParameterType.INTEGER).min(1).defaultValue("10").build();
 *
 *     public HasCoinsCondition() {
 *         super("mymod_has_coins", "mymod.conditions.has_coins", Category.PLAYER, List.of(Availability.WORLD), AMOUNT);
 *     }
 *
 *     @Override
 *     public boolean isMet(ParameterValues values, ConditionContext context) {
 *         Player player = context.getPlayer();
 *         Integer amount = values.getValidInt(AMOUNT);
 *         return (player != null) && (amount != null) && (getCoins(player) >= amount);
 *     }
 *
 *     @Override
 *     public boolean canRunAsync() {
 *         return false;
 *     }
 *
 * }
 * }</pre>
 */
public abstract class LocalizedCondition extends Condition {

    protected final String localizationKey;
    protected final Category category;
    protected final List<Availability> availability;
    private final List<Parameter> parameters;

    /**
     * @param id Has to be unique across all mods, so start it with your mod ID, like {@code mymod_has_coins}. Can only have the characters {@code a-z}, {@code 0-9}, {@code _} and {@code -}. Files of users have it, so if it changes
     *           one day, return the old one in {@link #getLegacyIdentifiers()}.
     * @param localizationKey What all keys in the language files start with, like {@code mymod.conditions.has_coins}.
     * @param availability See {@link #getAvailability()}.
     * @param parameters Everything that people can set. If one is missing here, user interfaces don't show it.
     */
    protected LocalizedCondition(@NotNull String id, @NotNull String localizationKey, @NotNull Category category, @NotNull List<Availability> availability, @NotNull Parameter... parameters) {
        super(id);
        this.localizationKey = Objects.requireNonNull(localizationKey);
        this.category = Objects.requireNonNull(category);
        this.availability = List.copyOf(availability);
        this.parameters = localizeParameters(localizationKey, Arrays.asList(parameters));
    }

    @Override
    @NotNull
    public final List<Parameter> getParameters() {
        return this.parameters;
    }

    @Override
    @NotNull
    public String getDisplayName() {
        return Translations.getName(this.localizationKey + ".name", this.getIdentifier());
    }

    @Override
    @Nullable
    public String getDescription() {
        return Translations.find(this.localizationKey + ".desc");
    }

    @Override
    @Nullable
    public String getSentenceText() {
        return Translations.find(this.localizationKey + SimpleCondition.SENTENCE_KEY);
    }

    @Override
    @Nullable
    public String getNegatedSentenceText() {
        return Translations.find(this.localizationKey + SimpleCondition.NEGATED_SENTENCE_KEY);
    }

    @Override
    @NotNull
    public Category getCategory() {
        return this.category;
    }

    @Override
    @NotNull
    public List<Availability> getAvailability() {
        return this.availability;
    }

}
