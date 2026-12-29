package de.keksuccino.persephone.placeholder;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.registry.Category;
import de.keksuccino.persephone.text.Translations;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * A placeholder with its texts in language files. All of them start with the localization key of the placeholder:
 *
 * <ul>
 *     <li>{@code .name}: The name. Without it, the name is a readable version of the identifier.</li>
 *     <li>{@code .desc}: The description, which doesn't have to exist.</li>
 *     <li>{@code .params.} and the name of a parameter: The texts of that parameter, see {@link Parameter.Builder#localizationKey(String)}. Parameters with an own key keep it.</li>
 * </ul>
 *
 * <pre>{@code
 * public class CoinsPlaceholder extends LocalizedPlaceholder {
 *
 *     private static final Parameter PLAYER = Parameter.builder("player", ParameterType.TEXT).defaultValue("Steve").build();
 *
 *     public CoinsPlaceholder() {
 *         super("mymod_coins", "mymod.placeholders.coins", Category.PLAYER, List.of(PlaceholderAvailability.WORLD), PLAYER);
 *     }
 *
 *     @Override
 *     public String getReplacementFor(DeserializedPlaceholderString dps) {
 *         return String.valueOf(getCoins(dps.getString(PLAYER)));
 *     }
 *
 * }
 * }</pre>
 */
public abstract class LocalizedPlaceholder extends Placeholder {

    protected final String localizationKey;
    protected final Category category;
    protected final List<PlaceholderAvailability> availability;
    private final List<Parameter> parameters;

    /**
     * @param availability See {@link #getAvailability()}.
     */
    protected LocalizedPlaceholder(@NotNull String id, @NotNull String localizationKey, @NotNull Category category, @NotNull List<PlaceholderAvailability> availability, @NotNull Parameter... parameters) {
        super(id);
        this.localizationKey = Objects.requireNonNull(localizationKey);
        this.category = Objects.requireNonNull(category);
        this.availability = List.copyOf(availability);
        this.parameters = localize(localizationKey, Arrays.asList(parameters));
    }

    /**
     * Gives all parameters without own localization key the one they have in the texts of their placeholder.
     */
    @NotNull
    static List<Parameter> localize(@NotNull String localizationKey, @NotNull List<Parameter> parameters) {
        return parameters.stream().map(parameter -> (parameter.getLocalizationKey() != null) ? parameter : parameter.toBuilder().localizationKey(localizationKey + ".params." + parameter.getName()).build()).toList();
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
    @NotNull
    public Category getCategory() {
        return this.category;
    }

    @Override
    @NotNull
    public List<PlaceholderAvailability> getAvailability() {
        return this.availability;
    }

}
