package de.keksuccino.persephone.util;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.assertEquals;

class CommandUtilsTest {

    @Test
    void allSuggestionsGetReturnedForEveryTypedText() {
        assertEquals(List.of("one", "two"), suggest((context, builder) -> CommandUtils.getStringSuggestions(builder, "one", "two")));
        assertEquals(List.of("one", "two"), suggest((context, builder) -> CommandUtils.buildStringSuggestionsList(context, "one", "two")));
    }

    private static List<String> suggest(SuggestionProvider<Object> provider) {
        CommandDispatcher<Object> dispatcher = new CommandDispatcher<>();
        dispatcher.register(LiteralArgumentBuilder.literal("test").then(RequiredArgumentBuilder.argument("value", StringArgumentType.word()).suggests(provider)));
        return dispatcher.getCompletionSuggestions(dispatcher.parse("test o", new Object())).join().getList().stream().map(Suggestion::getText).toList();
    }

}
