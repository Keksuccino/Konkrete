package de.keksuccino.persephone.placeholder;

import de.keksuccino.persephone.text.TextLines;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.Objects;

/**
 * A placeholder with its texts in language files: the name with the localization key itself, and the description with {@code .desc} at the end of the key.
 *
 * <pre>{@code
 * public class CoinsPlaceholder extends LocalizedPlaceholder {
 *
 *     public CoinsPlaceholder() {
 *         super("mymod_coins", "mymod.placeholders.coins", PlaceholderCategory.PLAYER, "player");
 *     }
 *
 *     @Override
 *     public String getReplacementFor(DeserializedPlaceholderString dps) {
 *         return String.valueOf(getCoins(dps.getString("player", "")));
 *     }
 *
 * }
 * }</pre>
 */
public abstract class LocalizedPlaceholder extends Placeholder {

    private static final String DESCRIPTION_SUFFIX = ".desc";

    protected final String localizationKey;
    protected final PlaceholderCategory category;
    private final List<String> valueNames;

    /**
     * @param category Placeholders with an own category can override {@link #getCategory()}.
     * @param valueNames The names of all values the placeholder supports.
     */
    protected LocalizedPlaceholder(@NotNull String id, @NotNull String localizationKey, @NotNull PlaceholderCategory category, @NotNull String... valueNames) {
        super(id);
        this.localizationKey = Objects.requireNonNull(localizationKey);
        this.category = Objects.requireNonNull(category);
        this.valueNames = List.of(valueNames);
    }

    @Override
    @NotNull
    public List<String> getValueNames() {
        return this.valueNames;
    }

    @Override
    @NotNull
    public String getDisplayName() {
        return Component.translatable(this.localizationKey).getString();
    }

    @Override
    @Nullable
    public List<String> getDescription() {
        String key = this.localizationKey + DESCRIPTION_SUFFIX;
        return Language.getInstance().has(key) ? TextLines.splitLines(Component.translatable(key).getString()) : null;
    }

    @Override
    @NotNull
    public String getCategory() {
        return this.category.getDisplayName();
    }

}
