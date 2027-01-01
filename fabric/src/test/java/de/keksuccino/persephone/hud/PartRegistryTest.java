package de.keksuccino.persephone.hud;

import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PartRegistryTest {

    private static final Identifier CHANGE = id("change");
    /** The registry keeps everything for the whole game, so every test needs its own IDs. */
    private static int testCount;

    private final List<HudPart> found = new ArrayList<>();
    private final List<HudPart> changed = new ArrayList<>();
    private Runnable removeFoundListener;
    private Runnable removeChangeListener;

    @NotNull
    private static Identifier id(@NotNull String path) {
        return Identifier.fromNamespaceAndPath("test", path + testCount);
    }

    @NotNull
    private static HudPart create(@NotNull String path) {
        return PartRegistry.create(id(path), HudPart.Origin.GUESSED, null);
    }

    @BeforeEach
    void listen() {
        testCount++;
        PartRegistry.runFoundListeners();
        PartRegistry.runChangeListeners();
        this.removeFoundListener = PartRegistry.onFound(this.found::add);
        this.removeChangeListener = PartRegistry.onChange(this.changed::add);
    }

    @AfterEach
    void stopListening() {
        this.removeFoundListener.run();
        this.removeChangeListener.run();
        for (HudChange change : List.copyOf(PartRegistry.getChanges())) PartRegistry.remove(change);
    }

    @Test
    void partsOnlyExistAfterTheyShowedUp() {
        HudPart part = PartRegistry.get(id("clock"));
        assertFalse(part.exists());
        HudChange change = PartRegistry.getChange(CHANGE, part).hide();
        assertSame(part, create("clock"));
        assertTrue(part.exists());
        assertEquals(List.of(change), part.getChanges());
        PartRegistry.runFoundListeners();
        PartRegistry.runFoundListeners();
        assertEquals(List.of(part), this.found);
    }

    @Test
    void parentsKnowTheirChildren() {
        HudPart parent = create("parent");
        HudPart child = create("child");
        PartRegistry.setParent(child, parent);
        assertEquals(List.of(child), parent.getChildren());
        assertThrows(IllegalArgumentException.class, () -> PartRegistry.setParent(parent, child));
        PartRegistry.remove(child);
        assertEquals(List.of(), parent.getChildren());
    }

    @Test
    void filtersAlsoApplyToNewParts() {
        HudPart old = create("old");
        HudChange change = PartRegistry.getChange(CHANGE, part -> part.getModId().equals("test") && !part.getId().getPath().startsWith("other")).hide();
        HudPart added = create("added");
        assertEquals(List.of(change), old.getChanges());
        assertEquals(List.of(change), added.getChanges());
        assertEquals(List.of(), create("other").getChanges());
        PartRegistry.runChangeListeners();
        assertTrue(this.changed.containsAll(List.of(old, added)));
        PartRegistry.remove(change);
        assertEquals(List.of(), added.getChanges());
    }

    @Test
    void removedFiltersDontComeBackWithThePart() {
        HudPart part = create("clock");
        HudChange filtered = PartRegistry.getChange(CHANGE, other -> other == part).hide();
        HudChange own = PartRegistry.getChange(CHANGE, part);
        PartRegistry.remove(part);
        PartRegistry.remove(filtered);
        create("clock");
        assertEquals(List.of(own), part.getChanges());
    }

    @Test
    void failingFiltersDontMatch() {
        HudPart part = create("part");
        PartRegistry.getChange(CHANGE, other -> {
            throw new IllegalStateException("Test");
        });
        assertEquals(List.of(), part.getChanges());
    }

    @Test
    void changesApplyByPriority() {
        HudPart part = create("part");
        HudChange late = PartRegistry.getChange(id("late"), part).priority(10);
        HudChange first = PartRegistry.getChange(id("first"), part);
        HudChange second = PartRegistry.getChange(id("second"), part);
        assertEquals(List.of(first, second, late), part.getChanges());
        first.priority(20);
        assertEquals(List.of(second, late, first), part.getChanges());
    }

    @Test
    void everythingMovesToTheNewId() {
        HudPart oldPart = create("old");
        HudPart child = create("child");
        PartRegistry.setParent(child, oldPart);
        HudChange change = PartRegistry.getChange(CHANGE, oldPart).hide();
        HudPart newPart = create("new");
        PartRegistry.rename(oldPart.getId(), newPart.getId());
        assertSame(newPart, PartRegistry.get(oldPart.getId()));
        assertFalse(oldPart.exists());
        assertNull(child.getParent());
        assertEquals(List.of(change), newPart.getChanges());
        assertSame(newPart, change.getPart());
        // Also for somebody who still has the old object
        assertSame(change, PartRegistry.getChange(CHANGE, oldPart));
        PartRegistry.runChangeListeners();
        assertTrue(this.changed.contains(newPart));
    }

    @Test
    void newerChangeWinsIfBothIdsHaveOne() {
        HudPart oldPart = create("old");
        HudPart newPart = create("new");
        HudChange oldChange = PartRegistry.getChange(CHANGE, oldPart);
        HudChange newChange = PartRegistry.getChange(CHANGE, newPart);
        PartRegistry.rename(oldPart.getId(), newPart.getId());
        assertEquals(List.of(newChange), newPart.getChanges());
        assertFalse(PartRegistry.getChanges().contains(oldChange));
    }

    @Test
    void oldIdsStillWorkAfterMoreThanOneRename() {
        Identifier first = id("first");
        Identifier second = id("second");
        Identifier third = id("third");
        PartRegistry.rename(first, second);
        PartRegistry.rename(second, third);
        // Going back would be a circle
        PartRegistry.rename(third, first);
        assertEquals(third, PartRegistry.get(first).getId());
        assertEquals(third, PartRegistry.get(second).getId());
    }

}
