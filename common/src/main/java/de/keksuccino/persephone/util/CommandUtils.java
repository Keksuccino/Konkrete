package de.keksuccino.persephone.util;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Creates suggestions for the arguments of commands, for {@link com.mojang.brigadier.builder.RequiredArgumentBuilder#suggests(com.mojang.brigadier.suggestion.SuggestionProvider)}.
 */
public class CommandUtils {

    /**
     * Returns the suggestions exactly like they are, in the given order and with duplicates. The list gets created in a background thread.
     * <p>
     * Selecting one of them replaces everything the context covers, which normally is the whole command that got typed so far. To only replace the current argument, use
     * {@link #getStringSuggestions(SuggestionsBuilder, String...)}.
     *
     * @param context The context of the command that needs the suggestions.
     * @param suggestions All suggestions. They don't get filtered by the text that already got typed.
     * @return The suggestions, once the background thread is done.
     */
    public static CompletableFuture<Suggestions> buildStringSuggestionsList(@NotNull CommandContext<?> context, @NotNull String... suggestions) {
        return CompletableFuture.supplyAsync(() -> {
            List<Suggestion> l = new ArrayList<>();
            Arrays.asList(suggestions).forEach(s -> l.add(new Suggestion(context.getRange(), s)));
            return new Suggestions(context.getRange(), l);
        });
    }

    /**
     * Returns the suggestions in alphabetical order and without duplicates. Selecting one of them replaces the current argument.
     *
     * @param builder The builder of the argument that needs the suggestions.
     * @param suggestions All suggestions. They don't get filtered by the text that already got typed, only a suggestion that is exactly the same as that text gets left out.
     * @return The suggestions, which are already complete.
     */
    public static CompletableFuture<Suggestions> getStringSuggestions(@NotNull SuggestionsBuilder builder, @NotNull String... suggestions) {
        Arrays.asList(suggestions).forEach(builder::suggest);
        return builder.buildFuture();
    }

}
