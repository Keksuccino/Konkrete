package de.keksuccino.persephone.condition;

import de.keksuccino.persephone.properties.Property;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

class ConditionGroupTest {

    // ---------------------------------------- Checking ----------------------------------------

    @Test
    void allNeedsEveryCondition() {
        assertTrue(ConditionGroup.allOf(TestConditions.met(), TestConditions.met()).isMet());
        assertFalse(ConditionGroup.allOf(TestConditions.met(), TestConditions.notMet()).isMet());
    }

    @Test
    void anyNeedsOneCondition() {
        assertTrue(ConditionGroup.anyOf(TestConditions.notMet(), TestConditions.met()).isMet());
        assertFalse(ConditionGroup.anyOf(TestConditions.notMet(), TestConditions.notMet()).isMet());
    }

    @Test
    void noneNeedsNoCondition() {
        assertTrue(ConditionGroup.noneOf(TestConditions.notMet(), TestConditions.notMet()).isMet());
        assertFalse(ConditionGroup.noneOf(TestConditions.notMet(), TestConditions.met()).isMet());
    }

    @Test
    void nestedGroupsActLikeOneCondition() {
        ConditionGroup firstMet = ConditionGroup.anyOf(ConditionGroup.allOf(TestConditions.met(), TestConditions.met()), ConditionGroup.allOf(TestConditions.met(), TestConditions.notMet()));
        ConditionGroup noneMet = ConditionGroup.anyOf(ConditionGroup.allOf(TestConditions.notMet(), TestConditions.met()), ConditionGroup.allOf(TestConditions.met(), TestConditions.notMet()));
        assertTrue(firstMet.isMet());
        assertFalse(noneMet.isMet());
    }

    @Test
    void checksInOrderAndStopsWhenTheResultIsClear() {
        assertFalse(ConditionGroup.allOf(TestConditions.notMet(), TestConditions.counting("group_all", true)).isMet());
        assertTrue(ConditionGroup.anyOf(TestConditions.met(), TestConditions.counting("group_any", true)).isMet());
        assertFalse(ConditionGroup.noneOf(TestConditions.met(), TestConditions.counting("group_none", true)).isMet());
        assertEquals(0, TestConditions.checks("group_all"));
        assertEquals(0, TestConditions.checks("group_any"));
        assertEquals(0, TestConditions.checks("group_none"));
    }

    @Test
    void emptyGroupsHaveNothingToCheck() {
        for (ConditionGroup.Mode mode : ConditionGroup.Mode.values()) {
            assertEquals(ConditionResult.SKIPPED, ConditionGroup.of(mode, List.of()).check(ConditionContext.DEFAULT));
            assertTrue(ConditionGroup.of(mode, List.of()).isMet());
        }
    }

    @Test
    void groupsIgnoreSkippedConditionsAndGroups() {
        assertTrue(ConditionGroup.allOf(TestConditions.unknown(), TestConditions.met()).isMet());
        assertFalse(ConditionGroup.anyOf(TestConditions.unknown(), TestConditions.notMet()).isMet());
        assertFalse(ConditionGroup.anyOf(ConditionGroup.EMPTY, TestConditions.notMet()).isMet());
        assertTrue(ConditionGroup.noneOf(TestConditions.unknown(), TestConditions.notMet()).isMet());
        assertEquals(ConditionResult.SKIPPED, ConditionGroup.anyOf(TestConditions.unknown(), ConditionGroup.EMPTY).check(ConditionContext.DEFAULT));
    }

    @Test
    void failingConditionsNeverBreakTheGroup() {
        assertFalse(ConditionGroup.allOf(TestConditions.failing(), TestConditions.met()).isMet());
        assertTrue(ConditionGroup.anyOf(TestConditions.failing(), TestConditions.met()).isMet());
    }

    // ---------------------------------------- Content ----------------------------------------

    @Test
    void changesCreateNewGroups() {
        ConditionInstance first = TestConditions.met();
        ConditionInstance second = TestConditions.notMet();
        ConditionGroup group = ConditionGroup.allOf(first);
        assertEquals(List.of(first, second), group.with(second).getNodes());
        assertEquals(List.of(second, first), group.with(0, second).getNodes());
        assertEquals(ConditionGroup.Mode.ANY, group.withMode(ConditionGroup.Mode.ANY).getMode());
        assertEquals("Name", group.withName("Name").with(second).getName());
        assertEquals(List.of(first), group.getNodes());
        assertThrows(IndexOutOfBoundsException.class, () -> group.with(2, second));
        assertThrows(UnsupportedOperationException.class, () -> group.getNodes().add(second));
    }

    @Test
    void nestedNodesCanGetReplacedAndRemoved() {
        ConditionInstance deep = TestConditions.met();
        ConditionGroup inner = ConditionGroup.anyOf(deep).withName("Inner");
        ConditionGroup untouched = ConditionGroup.noneOf(TestConditions.notMet());
        ConditionGroup outer = ConditionGroup.allOf(untouched, ConditionGroup.allOf(inner));
        ConditionInstance replacement = TestConditions.notMet();
        ConditionGroup replaced = outer.replace(deep, replacement);
        assertEquals("Inner", Objects.requireNonNull(replaced.findParent(replacement)).getName());
        assertFalse(replaced.contains(deep));
        assertSame(untouched, replaced.getNodes().getFirst());
        assertTrue(Objects.requireNonNull(outer.without(deep).findParent(untouched)).getAllInstances().size() == 1);
        assertTrue(outer.contains(deep));
        assertSame(outer, outer.replace(TestConditions.met(), replacement));
        assertSame(outer, outer.without(TestConditions.met()));
    }

    /** Two empty groups are equal, so changes have to look for the same object. */
    @Test
    void changesOnlyAffectTheSameObject() {
        ConditionGroup first = ConditionGroup.allOf();
        ConditionGroup second = ConditionGroup.allOf();
        ConditionGroup changed = ConditionGroup.allOf(first, second).replace(second, second.withName("Second"));
        assertSame(first, changed.getNodes().getFirst());
        assertEquals("Second", ((ConditionGroup) changed.getNodes().getLast()).getName());
    }

    @Test
    void findsNodesInNestedGroups() {
        ConditionInstance deep = TestConditions.met();
        ConditionInstance top = TestConditions.met();
        ConditionGroup inner = ConditionGroup.anyOf(deep);
        ConditionGroup outer = ConditionGroup.allOf(top, inner);
        assertSame(inner, outer.findParent(deep));
        assertSame(outer, outer.findParent(inner));
        assertNull(outer.findParent(TestConditions.met()));
        assertFalse(inner.contains(top));
        assertEquals(List.of(top, deep), outer.getAllInstances());
    }

    @Test
    void groupsCanOnlyBeNestedToACertainDepth() {
        ConditionGroup group = ConditionGroup.allOf(TestConditions.met());
        for (int depth = 1; depth < ConditionGroup.MAX_DEPTH; depth++) group = ConditionGroup.allOf(group);
        assertTrue(group.isMet());
        ConditionGroup deepest = group;
        assertThrows(IllegalArgumentException.class, () -> ConditionGroup.allOf(deepest));
        assertThrows(IllegalArgumentException.class, () -> ConditionGroup.EMPTY.with(deepest));
    }

    // ---------------------------------------- Comparing ----------------------------------------

    @Test
    void duplicatesOnlyHaveOtherIdentifiers() {
        ConditionGroup group = ConditionGroup.allOf(ConditionGroup.anyOf(TestConditions.met()).withName("Name"));
        ConditionGroup duplicate = group.duplicate();
        assertNotEquals(group.getAllInstances().getFirst().getIdentifier(), duplicate.getAllInstances().getFirst().getIdentifier());
        assertEquals("Name", ((ConditionGroup) duplicate.getNodes().getFirst()).getName());
        assertTrue(duplicate.hasSameContent(group));
        assertNotEquals(group, duplicate);
    }

    @Test
    void equalGroupsHaveTheSameNamesAndIdentifiers() {
        ConditionInstance instance = TestConditions.met();
        ConditionGroup group = ConditionGroup.allOf(instance);
        assertEquals(group, ConditionGroup.allOf(instance.withValue("result", "true")));
        assertEquals(group.hashCode(), ConditionGroup.allOf(instance.withValue("result", "true")).hashCode());
        assertNotEquals(group, group.withName("Name"));
        assertTrue(group.hasSameContent(group.withName("Name")));
        assertNotEquals(group, ConditionGroup.allOf(instance.withValue("result", "false")));
        assertEquals(ConditionGroup.EMPTY, new ArrayList<>(List.of(ConditionGroup.allOf())).getFirst());
    }

    @Test
    void sameContentNeedsSameModeAndOrder() {
        ConditionGroup group = ConditionGroup.allOf(TestConditions.met(), TestConditions.notMet());
        assertTrue(group.hasSameContent(ConditionGroup.allOf(TestConditions.met(), TestConditions.notMet())));
        assertFalse(group.hasSameContent(ConditionGroup.anyOf(TestConditions.met(), TestConditions.notMet())));
        assertFalse(group.hasSameContent(ConditionGroup.allOf(TestConditions.notMet(), TestConditions.met())));
        assertFalse(group.hasSameContent(ConditionGroup.allOf(TestConditions.met())));
        assertFalse(group.hasSameContent(TestConditions.met()));
    }

    /** That's why groups never change: the same object is the default and the current value. */
    @Test
    void worksAsDefaultValueOfProperties() {
        Property<ConditionGroup> property = new Property<>("conditions", ConditionGroup.EMPTY, ConditionGroup.PROPERTY_CODEC);
        ConditionGroup changed = property.get().with(TestConditions.met());
        property.set(changed);
        assertFalse(property.isDefault());
        assertEquals(changed, ConditionGroup.PROPERTY_CODEC.decode(ConditionGroup.PROPERTY_CODEC.encode(property.get())));
        property.resetToDefault();
        assertTrue(property.get().isEmpty());
    }

}
