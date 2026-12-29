package de.keksuccino.persephone.placeholder;

import de.keksuccino.persephone.text.Translations;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Locale;

/**
 * Something in a text that stops a placeholder from getting replaced or could make it return something unexpected, see {@link PlaceholderParser#findProblems(String)}.
 *
 * @param start The index of the first affected character.
 * @param end The index after the last affected character.
 * @param identifier The identifier of the affected placeholder, or NULL if it has none.
 * @param parameterName The name of the affected parameter, or NULL if the problem isn't about a parameter.
 */
public record PlaceholderProblem(@NotNull Type type, int start, int end, @Nullable String identifier, @Nullable String parameterName) {

    /**
     * The localized description of the problem.
     */
    @NotNull
    public Component getMessage() {
        Object[] arguments = switch (this.type) {
            case TEXT_TOO_LONG -> new Object[]{Translations.formatNumber(PlaceholderParser.MAX_TEXT_LENGTH)};
            case MISSING_PARAMETER, INVALID_PARAMETER -> new Object[]{this.identifier, this.parameterName};
            case UNKNOWN_PLACEHOLDER, CLIENT_ONLY -> new Object[]{this.identifier};
            case MISSING_END, MISSING_IDENTIFIER -> new Object[0];
        };
        return Component.translatable("persephone.placeholders.problem." + this.type.name().toLowerCase(Locale.ROOT), arguments);
    }

    public enum Type {

        /** The text is longer than {@link PlaceholderParser#MAX_TEXT_LENGTH}. */
        TEXT_TOO_LONG,
        /** The placeholder has no closing brace, or a quote is missing, so it isn't clear where the placeholder ends. */
        MISSING_END,
        /** The identifier is empty. */
        MISSING_IDENTIFIER,
        /** There is no placeholder with that identifier. */
        UNKNOWN_PLACEHOLDER,
        /** A parameter that isn't optional is missing or empty, or its value has no end. Only a hint, because most placeholders use a default value then. */
        MISSING_PARAMETER,
        /** The value doesn't fit to the parameter, for example because it should be a number. Only a hint, like {@link #MISSING_PARAMETER}. */
        INVALID_PARAMETER,
        /** The placeholder only works on the client, but this is a dedicated server. */
        CLIENT_ONLY

    }

}
