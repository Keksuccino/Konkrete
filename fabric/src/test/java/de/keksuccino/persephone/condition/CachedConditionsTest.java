package de.keksuccino.persephone.condition;

import de.keksuccino.persephone.placeholder.FreshValuesScope;
import de.keksuccino.persephone.placeholder.LocalVariables;
import de.keksuccino.persephone.threading.MainThread;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class CachedConditionsTest {

    private final AtomicLong millis = new AtomicLong(1_000L);
    private long duration = 100L;
    private final AtomicReference<String> met = new AtomicReference<>("true");
    /** Always the same one, because other conditions get checked again. */
    private ConditionNode node = ConditionInstance.of(TestConditions.RESULT, "result", "$$met");
    private final ConditionContext context = ConditionContext.of(LocalVariables.of("met", this.met::get));
    private final CachedConditions conditions = new CachedConditions(() -> this.node, () -> this.duration, () -> TimeUnit.MILLISECONDS.toNanos(this.millis.get()));
    private final AtomicBoolean mainThread = new AtomicBoolean(true);

    @BeforeEach
    void setSide() {
        MainThread.setSide(new MainThread.Side(true, this.mainThread::get));
    }

    @AfterEach
    void resetSide() {
        MainThread.setSide(null);
    }

    private void setMet(boolean met) {
        this.met.set(String.valueOf(met));
    }

    private boolean isMet() {
        return this.conditions.isMet(this.context);
    }

    @Test
    void keepsTheResultForTheDuration() {
        assertTrue(this.isMet());
        this.setMet(false);
        this.millis.addAndGet(99L);
        assertTrue(this.isMet());
        this.millis.addAndGet(1L);
        assertFalse(this.isMet());
    }

    @Test
    void zeroTurnsItOff() {
        this.duration = 0L;
        assertTrue(this.isMet());
        this.setMet(false);
        assertFalse(this.isMet());
    }

    @Test
    void clearingForgetsTheResult() {
        assertTrue(this.isMet());
        this.setMet(false);
        this.conditions.clear();
        assertFalse(this.isMet());
        this.setMet(true);
        CachedConditions.clearAll();
        assertTrue(this.isMet());
    }

    @Test
    void freshScopesCheckAgainAndKeepTheNewResult() {
        assertTrue(this.isMet());
        this.setMet(false);
        try (FreshValuesScope ignored = FreshValuesScope.enter()) {
            assertFalse(this.isMet());
        }
        this.setMet(true);
        assertFalse(this.isMet());
    }

    @Test
    void otherContextsAndConditionsGetCheckedAgain() {
        assertTrue(this.isMet());
        assertFalse(this.conditions.isMet(ConditionContext.of(LocalVariables.of("met", () -> "false"))));
        this.setMet(false);
        assertFalse(this.isMet());
        this.node = TestConditions.met();
        assertTrue(this.isMet());
    }

    @Test
    void clearsWhileCheckingMakeTheResultUnusable() {
        ConditionContext clearing = ConditionContext.of(LocalVariables.of("met", () -> {
            this.conditions.clear();
            return this.met.get();
        }));
        assertTrue(this.conditions.isMet(clearing));
        this.setMet(false);
        assertFalse(this.conditions.isMet(clearing));
    }

    /** In other threads, conditions that only work in the main thread are never met. */
    @Test
    void resultsOfOtherThreadsDontReachTheMainThread() {
        this.mainThread.set(false);
        this.node = ConditionInstance.of(TestConditions.MAIN_THREAD_ONLY);
        assertFalse(this.isMet());
        this.mainThread.set(true);
        assertTrue(this.isMet());
        this.mainThread.set(false);
        assertFalse(this.isMet());
    }

    @Test
    void assumedResultsStayInTheirTest() {
        this.setMet(false);
        ConditionInstance instance = (ConditionInstance) this.node;
        assertTrue(instance.testAssumingMet(this::isMet));
        assertFalse(this.isMet());
        assertTrue(instance.testAssumingMet(this::isMet));
    }

    @Test
    void clocksThatGoBackwardsDontKeepOldResults() {
        assertTrue(this.isMet());
        this.setMet(false);
        this.millis.addAndGet(-500L);
        assertFalse(this.isMet());
    }

}
