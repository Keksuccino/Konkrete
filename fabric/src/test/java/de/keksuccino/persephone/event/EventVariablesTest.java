package de.keksuccino.persephone.event;

import de.keksuccino.persephone.condition.ConditionContext;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.placeholder.LocalVariables;
import de.keksuccino.persephone.placeholder.PlaceholderParser;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

/**
 * What the setups of users get from an event.
 */
class EventVariablesTest {

    private final EventType.Builder<String> builder = TestEvents.builder("variables");

    /**
     * Fires the event once and returns its context.
     */
    @NotNull
    private static EventContext<?> fire(@NotNull EventType<String> event, @NotNull String data) {
        List<EventContext<?>> contexts = new ArrayList<>();
        EventType.Listener listener = EventTrigger.of(event).listen(contexts::add);
        event.fire(data);
        listener.remove();
        assertEquals(1, contexts.size());
        return contexts.getFirst();
    }

    // ---------------------------------------- Values ----------------------------------------

    @Test
    void valuesStayFromTheirOwnEvent() {
        EventType<String> event = this.builder.variable("length", ParameterType.INTEGER, text -> String.valueOf(text.length())).build();
        EventContext<?> first = fire(event, "first");
        EventContext<?> second = fire(event, "second one");
        assertEquals("first 5, $$other", PlaceholderParser.replacePlaceholders("$$text $$length, $$other", first.getVariables(), false));
        assertEquals("second one 10", PlaceholderParser.replacePlaceholders("$$text $$length", second.getVariables(), false));
        assertEquals(List.of("text", "length"), event.getVariables().stream().map(Parameter::getName).toList());
        assertEquals(event.getVariables(), first.getVariables().getDefinitions());
    }

    @Test
    void valuesOnlyGetCreatedOnceAndOnlyIfSomethingAsks() {
        AtomicInteger calls = new AtomicInteger();
        EventType<String> event = this.builder.variable("used", ParameterType.TEXT, text -> text + calls.incrementAndGet()).variable("unused", ParameterType.TEXT, text -> fail()).build();
        EventContext<?> context = fire(event, "a");
        assertSame(context.getVariables(), context.getVariables());
        assertEquals(0, calls.get());
        assertEquals("a1", context.getVariables().get("used"));
        assertEquals("a1", context.getConditionContext().getVariables().get("used"));
        assertEquals(1, calls.get());
    }

    @Test
    void missingValuesAreEmptyAndFailingOnesOnlyBreakThemselves() {
        AtomicInteger calls = new AtomicInteger();
        EventType<String> event = this.builder.variable("missing", ParameterType.TEXT, text -> {
            calls.incrementAndGet();
            return null;
        }).variable("failing", ParameterType.TEXT, text -> {
            throw new IllegalStateException("Test failure");
        }).build();
        LocalVariables variables = fire(event, "a").getVariables();
        assertEquals("", variables.get("missing"));
        assertEquals("", variables.get("missing"));
        assertEquals(1, calls.get());
        assertNull(variables.get("failing"));
        assertEquals("a", variables.get("text"));
    }

    // ---------------------------------------- Definitions ----------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {"", "with space", "$$name", "name!", "text"})
    void wrongAndUsedNamesAreAnError(String name) {
        Consumer<String> adder = variable -> this.builder.variable(variable, ParameterType.TEXT, text -> text);
        assertThrows(IllegalArgumentException.class, () -> adder.accept(name));
    }

    @Test
    void variablesTakeTheirTextsFromTheEventUnlessTheyHaveTheirOwn() {
        Parameter shared = Parameter.builder("shared", ParameterType.TEXT).localizationKey("shared.key").build();
        EventType<String> event = this.builder.variable(shared, text -> text).localizationKey("some.event").build();
        assertEquals("some.event.variables.text", event.getVariables().getFirst().getLocalizationKey());
        assertSame(shared, event.getVariables().getLast());
        assertNull(TestEvents.builder("without_key").build().getVariables().getFirst().getLocalizationKey());
    }

    @Test
    void builderChangesNoFinishedEvent() {
        EventType<String> event = this.builder.build();
        this.builder.variable("later", ParameterType.TEXT, text -> text).legacyIdentifiers("later");
        assertEquals(1, event.getVariables().size());
        assertEquals(List.of(), event.getLegacyIdentifiers());
        assertEquals(2, this.builder.build().getVariables().size());
    }

    // ---------------------------------------- Context ----------------------------------------

    @Test
    void contextKnowsItsEvent() {
        EventType<String> event = this.builder.build();
        EventContext<?> context = fire(event, "a");
        assertSame(event, context.getEvent());
        assertEquals("a", context.getData(event));
        assertNull(context.getData(TestEvents.builder("variables").build()));
        assertSame(context, context.getConditionContext().get(EventContext.KEY));
    }

    @Test
    void variablesOfTheEventWinInTheContextOfConditions() {
        LocalVariables own = LocalVariables.builder().variable("text", () -> "own").variable("other", () -> "other").build();
        ConditionContext context = fire(this.builder.conditionContext(text -> ConditionContext.of(own)).build(), "a").getConditionContext();
        assertEquals("a", context.getVariables().get("text"));
        assertEquals("other", context.getVariables().get("other"));
    }

}
