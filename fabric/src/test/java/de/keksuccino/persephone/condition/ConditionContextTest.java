package de.keksuccino.persephone.condition;

import de.keksuccino.persephone.placeholder.LocalVariables;
import de.keksuccino.persephone.threading.MainThread;
import net.minecraft.resources.Identifier;
import net.minecraft.util.context.ContextKey;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ConditionContextTest {

    private static final ContextKey<String> KEY = new ContextKey<>(Identifier.fromNamespaceAndPath(TestConditions.MOD_ID, "key"));

    @AfterEach
    void resetSide() {
        MainThread.setSide(null);
    }

    @Test
    void dedicatedServersHaveNoOwnPlayer() {
        MainThread.setSide(new MainThread.Side(false, () -> true));
        assertNull(ConditionContext.DEFAULT.getPlayer());
        assertNull(ConditionContext.DEFAULT.getLevel());
        assertFalse(ConditionContext.DEFAULT.isClientSide());
    }

    @Test
    void customDataReachesTheCondition() {
        ConditionContext context = ConditionContext.builder().with(KEY, "value").build();
        assertEquals("value", context.get(KEY));
        assertNull(ConditionContext.DEFAULT.get(KEY));
        assertNull(context.get(new ContextKey<>(KEY.name())));
        TestConditions.counting("context_data", true).isMet(context);
        assertEquals("value", TestConditions.lastCheck("context_data").context().get(KEY));
    }

    @Test
    void changedCopiesLeaveTheOriginalAlone() {
        LocalVariables variables = LocalVariables.of("name", () -> "value");
        ConditionContext original = ConditionContext.of(variables);
        ConditionContext copy = original.toBuilder().with(KEY, "value").build();
        assertSame(variables, copy.getVariables());
        assertEquals("value", copy.get(KEY));
        assertNull(original.get(KEY));
    }

}
